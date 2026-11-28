package com.nexvora.quizlab.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nexvora.quizlab.AppContainer
import com.nexvora.quizlab.ai.Difficulty
import com.nexvora.quizlab.ai.GeneratedQuestion
import com.nexvora.quizlab.ai.GenerationOutcome
import com.nexvora.quizlab.ai.InferenceException
import com.nexvora.quizlab.ai.QuestionMode
import com.nexvora.quizlab.ai.QuestionType
import com.nexvora.quizlab.ai.QuizLanguage
import com.nexvora.quizlab.ai.QuizRequest
import com.nexvora.quizlab.ai.RuntimeState
import com.nexvora.quizlab.data.AppSettings
import com.nexvora.quizlab.data.AttemptEntity
import com.nexvora.quizlab.data.ModelEntity
import com.nexvora.quizlab.data.QuizEntity
import com.nexvora.quizlab.data.ResultEntity
import com.nexvora.quizlab.data.StoredQuiz
import com.nexvora.quizlab.export.ExportedQuiz
import com.nexvora.quizlab.quiz.AnalyticsCalc
import com.nexvora.quizlab.quiz.AnalyticsSummary
import com.nexvora.quizlab.quiz.AnswerRecord
import com.nexvora.quizlab.quiz.ResultPoint
import com.nexvora.quizlab.quiz.ScoreSummary
import com.nexvora.quizlab.quiz.Scoring
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun <T : ViewModel> factory(container: AppContainer, create: (AppContainer) -> T): ViewModelProvider.Factory =
  object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST") override fun <V : ViewModel> create(modelClass: Class<V>): V = create(container) as V
  }

/** App-wide state: settings, installed models, the active model and the runtime status. */
class AppViewModel(private val c: AppContainer) : ViewModel() {
  val settings: StateFlow<AppSettings?> =
    c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
  val installed: StateFlow<List<ModelEntity>> =
    c.models.installed.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
  val runtimeState: StateFlow<RuntimeState> = c.runtime.state

  val activeModel: StateFlow<ModelEntity?> =
    combine(settings, installed) { s, list -> list.firstOrNull { it.id == s?.activeModelId } }
      .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  fun finishOnboarding() = viewModelScope.launch { c.settings.setOnboardingDone() }
  fun setTheme(t: com.nexvora.quizlab.data.ThemeMode) = viewModelScope.launch { c.settings.setTheme(t) }
  fun setDefaultLanguage(l: QuizLanguage) = viewModelScope.launch { c.settings.setDefaultLanguage(l) }
  fun setNotifications(on: Boolean) = viewModelScope.launch { c.settings.setNotifications(on) }
  fun setGpuEnabled(on: Boolean) = viewModelScope.launch { c.settings.setGpuEnabled(on) }
  fun setHfToken(t: String) = viewModelScope.launch { c.settings.setHfToken(t) }
  fun clearHistory() = viewModelScope.launch { c.quizzes.clearHistory() }
}

data class GeneratorForm(
  val topic: String = "",
  val subject: String = "",
  val mode: QuestionMode = QuestionMode.MCQ,
  val difficulty: Difficulty = Difficulty.MEDIUM,
  val count: Int = 10,
  val language: QuizLanguage = QuizLanguage.ENGLISH,
  val instructions: String = "",
)

sealed interface GenState {
  data object Idle : GenState
  /** The model is being loaded into memory before generation. */
  data class Loading(val modelName: String) : GenState
  data class Generating(val done: Int, val total: Int) : GenState
  data class Done(val questions: List<GeneratedQuestion>, val warnings: List<String>) : GenState
  data class Error(val message: String, val needsModel: Boolean = false) : GenState
}

class GeneratorViewModel(private val c: AppContainer) : ViewModel() {
  private val _form = MutableStateFlow(GeneratorForm())
  val form: StateFlow<GeneratorForm> = _form.asStateFlow()
  private val _state = MutableStateFlow<GenState>(GenState.Idle)
  val state: StateFlow<GenState> = _state.asStateFlow()
  private val _savedId = MutableStateFlow<Long?>(null)
  val savedId: StateFlow<Long?> = _savedId.asStateFlow()
  private var job: Job? = null
  private var usedModelName = ""
  private var langApplied = false

  fun update(block: (GeneratorForm) -> GeneratorForm) = _form.update(block)

  fun applyDefaultLanguage(l: QuizLanguage) {
    if (!langApplied) {
      langApplied = true
      _form.update { it.copy(language = l) }
    }
  }

  fun generate() {
    val f = _form.value
    if (f.topic.isBlank()) {
      _state.value = GenState.Error("Enter a topic or chapter first.")
      return
    }
    job?.cancel()
    _savedId.value = null
    job =
      viewModelScope.launch {
        val settings = c.settings.settings.first()
        val model = c.models.get(settings.activeModelId.orEmpty())
        if (model == null) {
          _state.value = GenState.Error("No AI model is active. Download or import one in the Model Center first.", needsModel = true)
          return@launch
        }
        usedModelName = model.name
        try {
          if (c.runtime.loadedModelId != model.id) {
            _state.value = GenState.Loading(model.name)
            c.runtime.load(model)
          }
        } catch (e: InferenceException) {
          _state.value = GenState.Error(e.message ?: "The model failed to initialise.")
          return@launch
        }
        _state.value = GenState.Generating(0, 1)
        val req = QuizRequest(f.topic, f.subject, f.mode, f.difficulty, f.count, f.language, f.instructions)
        when (val out = c.generator.generate(req) { d, t -> _state.value = GenState.Generating(d, t) }) {
          is GenerationOutcome.Success -> _state.value = GenState.Done(out.questions, out.warnings)
          is GenerationOutcome.Failure -> _state.value = GenState.Error(out.message)
        }
      }
  }

  fun cancel() {
    c.runtime.cancel()
    job?.cancel()
    _state.value = GenState.Idle
  }

  /** Saves the current result as a quiz (once) and returns its id through [onSaved]. */
  fun save(onSaved: (Long) -> Unit = {}) {
    val s = _state.value as? GenState.Done ?: return
    _savedId.value?.let {
      onSaved(it)
      return
    }
    val f = _form.value
    viewModelScope.launch {
      val id =
        c.quizzes.saveQuiz(
          title = f.topic.trim().take(60),
          topic = f.topic.trim(),
          subject = f.subject.trim(),
          mode = f.mode.name,
          difficulty = f.difficulty,
          language = f.language,
          generatedBy = usedModelName,
          questions = s.questions,
        )
      _savedId.value = id
      onSaved(id)
    }
  }
}

sealed interface PlayerState {
  data object Loading : PlayerState
  data class Missing(val message: String) : PlayerState
  data class Active(
    val quiz: QuizEntity,
    val questions: List<GeneratedQuestion>,
    val index: Int,
    val answers: Map<Int, AnswerRecord>,
    val elapsedSeconds: Long,
    val revealedShort: Set<Int>,
  ) : PlayerState
  data class Finished(val resultId: Long) : PlayerState
}

class PlayerViewModel(private val c: AppContainer, private val quizId: Long) : ViewModel() {
  private val _state = MutableStateFlow<PlayerState>(PlayerState.Loading)
  val state: StateFlow<PlayerState> = _state.asStateFlow()
  private var timer: Job? = null
  private var dirtySince = 0

  init {
    viewModelScope.launch {
      val stored = c.quizzes.load(quizId)
      if (stored == null || stored.questions.isEmpty()) {
        _state.value = PlayerState.Missing("This quiz no longer exists.")
        return@launch
      }
      val att = c.quizzes.attempt(quizId)
      val answers = att?.let { Scoring.decode(it.answersJson) } ?: emptyMap()
      _state.value =
        PlayerState.Active(
          stored.quiz,
          stored.questions,
          (att?.currentIndex ?: 0).coerceIn(0, stored.questions.lastIndex),
          answers,
          att?.elapsedSeconds ?: 0,
          revealedShort = answers.filter { it.value.selfCorrect != null }.keys,
        )
      startTimer()
    }
  }

  private fun startTimer() {
    timer?.cancel()
    timer =
      viewModelScope.launch {
        while (true) {
          delay(1000)
          mutate { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
          if (++dirtySince >= 10) persist()
        }
      }
  }

  private inline fun mutate(block: (PlayerState.Active) -> PlayerState.Active) {
    val s = _state.value as? PlayerState.Active ?: return
    _state.value = block(s)
  }

  fun select(index: Int, answer: String) {
    mutate { it.copy(answers = it.answers + (index to AnswerRecord(answer, null))) }
    persist()
  }

  fun typeShort(index: Int, text: String) =
    mutate { s ->
      s.copy(answers = s.answers + (index to AnswerRecord(text, s.answers[index]?.selfCorrect)))
    }

  fun revealShort(index: Int) = mutate { it.copy(revealedShort = it.revealedShort + index) }

  fun gradeShort(index: Int, correct: Boolean) {
    mutate { s -> s.copy(answers = s.answers + (index to AnswerRecord(s.answers[index]?.answer.orEmpty(), correct))) }
    persist()
  }

  fun goTo(i: Int) {
    mutate { it.copy(index = i.coerceIn(0, it.questions.lastIndex)) }
    persist()
  }

  fun persist() {
    val s = _state.value as? PlayerState.Active ?: return
    dirtySince = 0
    viewModelScope.launch { c.quizzes.saveAttempt(quizId, s.index, s.answers, s.elapsedSeconds) }
  }

  fun unanswered(): Int {
    val s = _state.value as? PlayerState.Active ?: return 0
    return s.questions.indices.count { !Scoring.isAnswered(s.questions[it], s.answers[it]) }
  }

  fun submit() {
    val s = _state.value as? PlayerState.Active ?: return
    timer?.cancel()
    viewModelScope.launch {
      val score = Scoring.score(s.questions, s.answers)
      val id = c.quizzes.saveResult(s.quiz, score, s.answers, s.elapsedSeconds)
      _state.value = PlayerState.Finished(id)
    }
  }

  override fun onCleared() {
    timer?.cancel()
    super.onCleared()
  }
}

data class ResultDetail(
  val result: ResultEntity,
  val quiz: StoredQuiz?,
  val answers: Map<Int, AnswerRecord>,
  val score: ScoreSummary,
)

class ResultViewModel(private val c: AppContainer, private val resultId: Long) : ViewModel() {
  private val _detail = MutableStateFlow<ResultDetail?>(null)
  val detail: StateFlow<ResultDetail?> = _detail.asStateFlow()
  private val _missing = MutableStateFlow(false)
  val missing: StateFlow<Boolean> = _missing.asStateFlow()

  init {
    viewModelScope.launch {
      val r = c.quizzes.result(resultId)
      if (r == null) {
        _missing.value = true
        return@launch
      }
      val quiz = c.quizzes.load(r.quizId)
      _detail.value =
        ResultDetail(r, quiz, Scoring.decode(r.answersJson), ScoreSummary(r.total, r.correct, r.incorrect, r.skipped))
    }
  }

  /** Discards the unfinished attempt (if any) so "Try again" starts from question 1. */
  fun restart(onReady: (Long) -> Unit) {
    val q = _detail.value?.result?.quizId ?: return
    viewModelScope.launch {
      c.quizzes.clearAttempt(q)
      onReady(q)
    }
  }
}

enum class LibraryFilter(val label: String) {
  ALL("All"),
  UNFINISHED("Unfinished"),
  EASY("Easy"),
  MEDIUM("Medium"),
  HARD("Hard"),
}

data class LibraryItem(val quiz: QuizEntity, val unfinished: AttemptEntity?)

class LibraryViewModel(private val c: AppContainer) : ViewModel() {
  val query = MutableStateFlow("")
  val filter = MutableStateFlow(LibraryFilter.ALL)

  val items: StateFlow<List<LibraryItem>> =
    combine(c.quizzes.quizzes, c.quizzes.attempts, query, filter) { quizzes, attempts, q, f ->
        val byQuiz = attempts.associateBy { it.quizId }
        quizzes
          .map { LibraryItem(it, byQuiz[it.id]) }
          .filter { item ->
            val matches =
              q.isBlank() ||
                item.quiz.title.contains(q, true) ||
                item.quiz.topic.contains(q, true) ||
                item.quiz.subject.contains(q, true)
            val passes =
              when (f) {
                LibraryFilter.ALL -> true
                LibraryFilter.UNFINISHED -> item.unfinished != null
                LibraryFilter.EASY -> item.quiz.difficulty == Difficulty.EASY.name
                LibraryFilter.MEDIUM -> item.quiz.difficulty == Difficulty.MEDIUM.name
                LibraryFilter.HARD -> item.quiz.difficulty == Difficulty.HARD.name
              }
            matches && passes
          }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val totalCount: StateFlow<Int> =
    c.quizzes.quizzes.map { it.size }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  fun rename(id: Long, title: String) = viewModelScope.launch { c.quizzes.rename(id, title) }
  fun delete(id: Long) = viewModelScope.launch { c.quizzes.delete(id) }
  fun restart(id: Long, onReady: () -> Unit) =
    viewModelScope.launch {
      c.quizzes.clearAttempt(id)
      onReady()
    }

  suspend fun exportable(id: Long): ExportedQuiz? {
    val s = c.quizzes.load(id) ?: return null
    return ExportedQuiz(
      title = s.quiz.title,
      topic = s.quiz.topic,
      subject = s.quiz.subject,
      language = runCatching { QuizLanguage.valueOf(s.quiz.language).label }.getOrDefault(s.quiz.language),
      difficulty = runCatching { Difficulty.valueOf(s.quiz.difficulty).label }.getOrDefault(s.quiz.difficulty),
      questions = s.questions,
    )
  }
}

class HomeViewModel(private val c: AppContainer) : ViewModel() {
  val recent: StateFlow<List<QuizEntity>> =
    c.quizzes.quizzes.map { it.take(5) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
  val completed: StateFlow<Int> =
    c.quizzes.results.map { it.size }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
  val unfinished: StateFlow<Int> =
    c.quizzes.attempts.map { it.size }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
}

class AnalyticsViewModel(private val c: AppContainer) : ViewModel() {
  val summary: StateFlow<AnalyticsSummary?> =
    c.quizzes.results
      .map { rs ->
        AnalyticsCalc.summarize(
          rs.map { ResultPoint(it.subject, it.percentage, it.timeSeconds, it.completedAt) },
          LocalDate.now(),
        )
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
  val history: StateFlow<List<ResultEntity>> =
    c.quizzes.results.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}
