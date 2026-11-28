package com.nexvora.quizlab.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nexvora.quizlab.AppContainer
import com.nexvora.quizlab.ai.InferenceException
import com.nexvora.quizlab.ai.RuntimeState
import com.nexvora.quizlab.data.AppSettings
import com.nexvora.quizlab.data.ModelEntity
import com.nexvora.quizlab.downloader.DownloadUiState
import com.nexvora.quizlab.model.CatalogModel
import com.nexvora.quizlab.model.Compatibility
import com.nexvora.quizlab.model.CompatibilityChecker
import com.nexvora.quizlab.model.DeviceProfile
import com.nexvora.quizlab.model.ImportResult
import com.nexvora.quizlab.model.ModelTier
import com.nexvora.quizlab.model.StorageInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ModelCenterState(
  val catalog: List<CatalogModel>,
  val installed: List<ModelEntity>,
  val downloads: Map<String, DownloadUiState>,
  val activeId: String?,
  val device: DeviceProfile,
  val compat: Map<String, Compatibility>,
  val recommended: Map<ModelTier, CatalogModel?>,
  val storage: StorageInfo,
  val runtime: RuntimeState,
  val hasToken: Boolean,
  val notificationsEnabled: Boolean,
  val gpuEnabled: Boolean,
)

class ModelCenterViewModel(private val c: AppContainer) : ViewModel() {
  private val _message = MutableStateFlow<String?>(null)
  val message: StateFlow<String?> = _message.asStateFlow()
  private val _busy = MutableStateFlow<String?>(null)
  /** Non-null while an activation or import is in progress (the text names the step). */
  val busy: StateFlow<String?> = _busy.asStateFlow()

  val state: StateFlow<ModelCenterState?> =
    combine(
        c.models.installed,
        c.downloads.states,
        c.settings.settings,
        c.runtime.state,
      ) { installed, downloads, settings: AppSettings, runtime ->
        val device = c.models.deviceProfile()
        val ids = installed.mapNotNull { it.catalogId }.toSet()
        val cpuAlt = c.models.catalog.filter { m -> m.accelerators.any { it.equals("cpu", true) } }.sortedBy { it.sizeBytes }
        val compat =
          c.models.catalog.associate { m ->
            m.id to CompatibilityChecker.check(m, device, m.id in ids, cpuAlt.filter { it.id != m.id }.take(2).map { it.name })
          }
        ModelCenterState(
          catalog = c.models.catalog,
          installed = installed,
          downloads = downloads,
          activeId = settings.activeModelId,
          device = device,
          compat = compat,
          recommended = CompatibilityChecker.recommend(c.models.catalog, device, ids),
          storage = c.models.storageInfo(installed),
          runtime = runtime,
          hasToken = settings.hfToken.isNotBlank(),
          notificationsEnabled = settings.notificationsEnabled,
          gpuEnabled = settings.gpuEnabled,
        )
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

  fun consumeMessage() {
    _message.value = null
  }

  fun isMetered(): Boolean = c.models.isOnMeteredNetwork()

  fun download(model: CatalogModel) {
    if (!c.models.hasNetwork()) {
      _message.value = "No internet connection. Connect to Wi‑Fi or mobile data and try again."
      return
    }
    if (!c.downloads.start(model)) _message.value = "${model.name} is already downloading or installed."
  }

  fun pause(id: String) = c.downloads.pause(id)
  fun cancel(model: CatalogModel) = c.downloads.cancel(model.id, model)

  fun activate(id: String) {
    viewModelScope.launch {
      _busy.value = "Loading model into memory…"
      val r = c.models.activate(id)
      _busy.value = null
      _message.value = if (r.isSuccess) "Model activated." else r.exceptionOrNull()?.message ?: "Activation failed."
    }
  }

  fun delete(id: String) {
    viewModelScope.launch {
      val active = c.settings.settings.first().activeModelId
      c.models.delete(id, active)
      _message.value = "Model deleted."
    }
  }

  /** Deletes the installed file and starts a fresh download of the same catalog model. */
  fun redownload(model: CatalogModel) {
    viewModelScope.launch {
      val active = c.settings.settings.first().activeModelId
      c.models.delete(model.id, active)
      download(model)
    }
  }

  fun import(uri: Uri) {
    viewModelScope.launch {
      _busy.value = "Importing and validating…"
      when (val r = c.models.importModel(uri)) {
        is ImportResult.Imported -> _message.value = "Imported ${r.model.name}. Tap Activate to use it."
        is ImportResult.Rejected -> _message.value = r.reason
      }
      _busy.value = null
    }
  }
}

sealed interface TestState {
  data object Idle : TestState
  data object Running : TestState
  data class Done(val output: String, val millis: Long) : TestState
  data class Failed(val message: String) : TestState
}

class ModelTestViewModel(private val c: AppContainer) : ViewModel() {
  private val _state = MutableStateFlow<TestState>(TestState.Idle)
  val state: StateFlow<TestState> = _state.asStateFlow()

  fun run(prompt: String) {
    if (_state.value == TestState.Running) return
    viewModelScope.launch {
      _state.value = TestState.Running
      val settings = c.settings.settings.first()
      val model = c.models.get(settings.activeModelId.orEmpty())
      if (model == null) {
        _state.value = TestState.Failed("No active model. Activate one in the Model Center.")
        return@launch
      }
      try {
        if (c.runtime.loadedModelId != model.id) c.runtime.load(model)
        val t0 = System.currentTimeMillis()
        val out = c.runtime.generate("You are a helpful assistant. Answer briefly.", prompt, null)
        _state.value = TestState.Done(out.trim(), System.currentTimeMillis() - t0)
      } catch (e: InferenceException) {
        _state.value = TestState.Failed(e.message ?: "The model failed.")
      }
    }
  }

  fun cancel() {
    c.runtime.cancel()
    _state.value = TestState.Idle
  }
}
