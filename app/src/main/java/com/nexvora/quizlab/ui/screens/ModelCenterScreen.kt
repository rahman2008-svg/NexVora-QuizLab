package com.nexvora.quizlab.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexvora.quizlab.ai.RuntimeState
import com.nexvora.quizlab.data.ModelEntity
import com.nexvora.quizlab.downloader.DownloadError
import com.nexvora.quizlab.downloader.DownloadPhase
import com.nexvora.quizlab.downloader.DownloadUiState
import com.nexvora.quizlab.model.CatalogModel
import com.nexvora.quizlab.model.CompatLevel
import com.nexvora.quizlab.model.Compatibility
import com.nexvora.quizlab.model.ModelTier
import com.nexvora.quizlab.model.formatBytes
import com.nexvora.quizlab.ui.AppViewModel
import com.nexvora.quizlab.ui.ModelCenterState
import com.nexvora.quizlab.ui.ModelCenterViewModel
import com.nexvora.quizlab.ui.ModelTestViewModel
import com.nexvora.quizlab.ui.TestState
import com.nexvora.quizlab.ui.components.*
import com.nexvora.quizlab.ui.theme.Qz

private enum class Tab(val label: String) { RECOMMENDED("Recommended"), ALL("All Models"), DOWNLOADED("Downloaded") }

fun formatEta(seconds: Long?): String =
  when {
    seconds == null -> "calculating…"
    seconds < 60 -> "~${seconds.coerceAtLeast(1)} sec"
    seconds < 3600 -> "~${(seconds + 59) / 60} min"
    else -> "~${seconds / 3600} h ${(seconds % 3600) / 60} min"
  }

/** Everything the Model Center needs to start downloads: metered-data confirmation and notification permission. */
@Composable
private fun rememberDownloadStarter(vm: ModelCenterViewModel, notificationsEnabled: Boolean): (CatalogModel) -> Unit {
  val ctx = LocalContext.current
  var pending by remember { mutableStateOf<CatalogModel?>(null) }
  var confirmMetered by remember { mutableStateOf<CatalogModel?>(null) }
  val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    pending?.let { vm.download(it) }
    pending = null
  }
  confirmMetered?.let { m ->
    AlertDialog(
      onDismissRequest = { confirmMetered = null },
      title = { Text("Use mobile data?") },
      text = { Text("${m.name} is ${formatBytes(m.sizeBytes)}. You are not on an unmetered Wi‑Fi connection, so this may use a large part of your data plan.") },
      confirmButton = { TextButton({ val x = m; confirmMetered = null; pending = x; startWithPermission(ctx, notificationsEnabled, permission) { vm.download(x); pending = null } }) { Text("Download anyway") } },
      dismissButton = { TextButton({ confirmMetered = null }) { Text("Cancel") } },
    )
  }
  return { m ->
    if (vm.isMetered()) confirmMetered = m
    else {
      pending = m
      startWithPermission(ctx, notificationsEnabled, permission) { vm.download(m); pending = null }
    }
  }
}

private fun startWithPermission(
  ctx: android.content.Context,
  enabled: Boolean,
  launcher: androidx.activity.result.ActivityResultLauncher<String>,
  proceed: () -> Unit,
) {
  val needs =
    enabled && Build.VERSION.SDK_INT >= 33 &&
      ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
  if (needs) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else proceed()
}

@Composable
fun ModelCenterScreen(vm: ModelCenterViewModel, onBack: () -> Unit, onDetails: (String) -> Unit, onTest: () -> Unit, onSettings: () -> Unit) {
  val st by vm.state.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  val busy by vm.busy.collectAsStateWithLifecycle()
  val ctx = LocalContext.current
  var tab by remember { mutableStateOf(Tab.RECOMMENDED) }
  val c = Qz.colors
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if (uri != null) vm.import(uri) }
  LaunchedEffect(message) { message?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.consumeMessage() } }

  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("Model Manager", onBack)
    val s = st
    if (s == null) { Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Loading…", color = c.textSecondary) }; return@Column }
    val startDownload = rememberDownloadStarter(vm, s.notificationsEnabled)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      item {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
          Box(Modifier.size(84.dp).clip(androidx.compose.foundation.shape.CircleShape).then(Modifier), Alignment.Center) {
            BrandLogo(84.dp)
          }
          Text("Download AI Model", style = androidx.compose.material3.MaterialTheme.typography.titleLarge, color = c.textPrimary)
          Text("Models run fully on your device. Pick one that fits it.", color = c.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
      }
      // Active model
      item { SectionTitle("Active model") }
      item {
        val active = s.installed.firstOrNull { it.id == s.activeId }
        GlassCard(Modifier.fillMaxWidth(), glow = active != null) {
          if (active == null) {
            Text("No active model", color = c.error, fontWeight = FontWeight.SemiBold)
            Text("Download or import a model, then tap Activate. Quiz generation needs one.", color = c.textSecondary, fontSize = 13.sp)
          } else {
            BackendStatus(active, s.runtime, s.gpuEnabled)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlineButton("Test model", onTest, icon = Icons.Filled.Speed)
              OutlineButton("Details", { onDetails(active.catalogId ?: active.id) })
            }
          }
        }
      }
      busy?.let { b -> item { GlassCard(Modifier.fillMaxWidth(), glow = true) { Text(b, color = c.textPrimary); Spacer(Modifier.height(8.dp)); androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent, trackColor = c.surfaceHigh) } } }
      // Tabs
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Tab.entries.forEach { t -> PillChoice(t.label, tab == t, { tab = t }) } }
      }
      when (tab) {
        Tab.RECOMMENDED -> {
          item { Text("Picked from the catalog using this device's Android version, free storage, RAM and CPU, and each model's documented requirements.", color = c.textSecondary, fontSize = 12.sp) }
          ModelTier.entries.forEach { tier ->
            item { SectionTitle(tier.label) }
            val m = s.recommended[tier]
            if (m == null) {
              item { Text("No verified model in this tier fits this device without a documented warning. See All Models for details.", color = c.textSecondary, fontSize = 13.sp) }
            } else item(key = "rec-${m.id}") { ModelCard(m, s, startDownload, vm, onDetails) }
          }
        }
        Tab.ALL -> {
          if (s.catalog.isEmpty()) item { CatalogEmpty() }
          items(s.catalog, key = { "all-${it.id}" }) { m -> ModelCard(m, s, startDownload, vm, onDetails) }
        }
        Tab.DOWNLOADED -> {
          if (s.installed.isEmpty()) item { EmptyState("Nothing downloaded yet", "Download a model from Recommended or All Models, or import a .litertlm file you already have.") }
          items(s.installed, key = { "dl-${it.id}" }) { e -> InstalledCard(e, s, vm, onDetails) }
        }
      }
      item { SectionTitle("Import a local model") }
      item {
        GlassCard(Modifier.fillMaxWidth()) {
          Text("Already have a LiteRT-LM model? Import a .litertlm file with the system file picker. It is copied into app storage and checked by the runtime before it is added. GGUF, GGML and plain TFLite files are not compatible and are rejected — renaming them does not help.", color = c.textSecondary, fontSize = 13.sp)
          Spacer(Modifier.height(10.dp))
          GradientButton("Import model file", { picker.launch(arrayOf("*/*")) }, icon = Icons.Filled.FileUpload)
        }
      }
      item { SectionTitle("Storage & device") }
      item {
        GlassCard(Modifier.fillMaxWidth()) {
          Text("Free storage: ${formatBytes(s.storage.freeBytes)} of ${formatBytes(s.storage.totalBytes)}", color = c.textPrimary, fontSize = 13.sp)
          Text("Models: ${formatBytes(s.storage.modelsBytes)} · partial downloads: ${formatBytes(s.storage.partialBytes)}", color = c.textSecondary, fontSize = 13.sp)
          Text("Device RAM: ${"%.1f".format(s.device.totalRamGb)} GB · Android API ${s.device.androidSdk}", color = c.textSecondary, fontSize = 13.sp)
          Text("CPU ABIs: ${s.device.abis.joinToString()}", color = c.textSecondary, fontSize = 13.sp)
          Spacer(Modifier.height(8.dp))
          Text(if (s.hasToken) "Hugging Face token: saved" else "Hugging Face token: not set (gated models need one)", color = c.textSecondary, fontSize = 12.sp)
          OutlineButton("Open settings", onSettings, Modifier.padding(top = 8.dp))
        }
      }
    }
  }
}

@Composable
private fun CatalogEmpty() =
  EmptyState("No verified models available", "The model catalog could not be loaded. You can still import a compatible .litertlm file below.")

@Composable
private fun ModelCard(m: CatalogModel, s: ModelCenterState, startDownload: (CatalogModel) -> Unit, vm: ModelCenterViewModel, onDetails: (String) -> Unit) {
  val c = Qz.colors
  val installed = s.installed.firstOrNull { it.catalogId == m.id }
  val dl = s.downloads[m.id]
  val compat = s.compat[m.id]
  val isActive = installed != null && s.activeId == installed.id
  GlassCard(Modifier.fillMaxWidth(), glow = isActive) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(m.name, color = c.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("${m.provider} · v${m.version}", color = c.textSecondary, fontSize = 12.sp)
      }
      if (isActive) QzBadge("Active", c.success) else if (installed != null) QzBadge("Downloaded", c.accent)
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      QzBadge(m.tier.label, c.accent)
      QzBadge(formatBytes(m.sizeBytes), c.textSecondary)
      if (m.minRamGb != null) QzBadge("RAM ${m.minRamGb} GB", c.textSecondary)
    }
    Spacer(Modifier.height(8.dp))
    Text("Format: ${m.format}", color = c.textSecondary, fontSize = 12.sp)
    Text("Languages: not documented in the catalog (use Test model to check Bangla/English output)", color = c.textSecondary, fontSize = 12.sp)
    Text("Context length: ${m.contextLength?.let { "%,d tokens".format(it) } ?: "not documented"} · output limit ${m.maxTokens} tokens", color = c.textSecondary, fontSize = 12.sp)
    Text("Capabilities: text generation${if (m.multimodal) ", image/audio input (not used by QuizLab)" else ""}", color = c.textSecondary, fontSize = 12.sp)
    if (compat != null) CompatLine(compat)
    Spacer(Modifier.height(10.dp))
    when {
      dl != null && dl.phase != DownloadPhase.COMPLETED -> DownloadPanel(m, dl, startDownload, vm)
      installed != null -> {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (!isActive) GradientButton("Activate", { vm.activate(installed.id) }, icon = Icons.Filled.CheckCircle)
          OutlineButton("Details", { onDetails(m.id) })
        }
      }
      else -> {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          GradientButton("Download", { startDownload(m) }, enabled = compat?.isBlocking != true, icon = Icons.Filled.Download)
          OutlineButton("Details", { onDetails(m.id) })
        }
      }
    }
  }
}

@Composable
private fun CompatLine(compat: Compatibility) {
  val c = Qz.colors
  val (label, col) =
    when (compat.level) {
      CompatLevel.COMPATIBLE -> "Compatible with this device" to c.success
      CompatLevel.LIMITED -> "May struggle on this device" to Color(0xFFFFC857)
      CompatLevel.INCOMPATIBLE -> "Not compatible" to c.error
    }
  Text(label, color = col, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
  compat.reasons.forEach { Text("• $it", color = c.textSecondary, fontSize = 12.sp) }
}

/** Full download-manager panel: ring, bytes, speed, ETA and the pause/resume/cancel/retry controls. */
@Composable
private fun DownloadPanel(m: CatalogModel, dl: DownloadUiState, startDownload: (CatalogModel) -> Unit, vm: ModelCenterViewModel) {
  val c = Qz.colors
  val p = dl.progress
  Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    ProgressRing(p?.fraction ?: 0f, "${p?.percent ?: 0}%", 120.dp)
    Spacer(Modifier.height(8.dp))
    val title = when (dl.phase) {
      DownloadPhase.QUEUED -> "Queued…"
      DownloadPhase.DOWNLOADING -> "Downloading ${m.name}"
      DownloadPhase.VERIFYING -> "Verifying file…"
      DownloadPhase.PAUSED -> "Paused"
      DownloadPhase.FAILED -> "Download failed"
      else -> ""
    }
    Text(title, color = if (dl.phase == DownloadPhase.FAILED) c.error else c.textPrimary, fontWeight = FontWeight.SemiBold)
    Text("${formatBytes(p?.downloadedBytes ?: 0)} / ${formatBytes(m.sizeBytes)}", color = c.textSecondary, fontSize = 13.sp)
    QzLinearProgress(p?.fraction ?: 0f, Modifier.padding(vertical = 8.dp))
    if (dl.phase == DownloadPhase.DOWNLOADING && p != null) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(if (p.bytesPerSecond > 0) "${formatBytes(p.bytesPerSecond)}/s" else "measuring speed…", color = c.accent, fontSize = 13.sp)
        Text("Remaining ${formatEta(p.etaSeconds)}", color = c.textSecondary, fontSize = 13.sp)
      }
    }
    if (dl.phase == DownloadPhase.FAILED) {
      Text(dl.error?.userMessage ?: "The download failed.", color = c.textSecondary, fontSize = 12.sp, textAlign = TextAlign.Center)
      if (!dl.detail.isNullOrBlank() && dl.error == DownloadError.INVALID_MODEL) Text(dl.detail, color = c.textSecondary, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      when (dl.phase) {
        DownloadPhase.DOWNLOADING, DownloadPhase.QUEUED -> OutlineButton("Pause", { vm.pause(m.id) }, icon = Icons.Filled.Pause)
        DownloadPhase.PAUSED -> GradientButton("Resume", { startDownload(m) }, icon = Icons.Filled.PlayArrow)
        DownloadPhase.FAILED -> GradientButton("Retry", { startDownload(m) }, icon = Icons.Filled.Refresh)
        else -> Unit
      }
      if (dl.phase != DownloadPhase.VERIFYING) OutlineButton("Cancel", { vm.cancel(m) }, danger = true)
    }
    if (dl.phase == DownloadPhase.DOWNLOADING || dl.phase == DownloadPhase.QUEUED) {
      Text("Tip: use Wi‑Fi for faster downloads. Downloads continue while the app is in the background.", color = c.textSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp), textAlign = TextAlign.Center)
    }
  }
}

@Composable
private fun InstalledCard(e: ModelEntity, s: ModelCenterState, vm: ModelCenterViewModel, onDetails: (String) -> Unit) {
  val c = Qz.colors
  val isActive = s.activeId == e.id
  GlassCard(Modifier.fillMaxWidth(), glow = isActive) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(e.name, color = c.textPrimary, fontWeight = FontWeight.Bold)
        Text("${e.provider} · ${formatBytes(e.sizeBytes)}", color = c.textSecondary, fontSize = 12.sp)
      }
      if (isActive) QzBadge("Active", c.success)
    }
    e.checksumNote?.let { Text(it, color = c.textSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (!isActive) GradientButton("Activate", { vm.activate(e.id) })
      OutlineButton("Details", { onDetails(e.catalogId ?: e.id) })
    }
  }
}

@Composable
fun ModelDetailsScreen(vm: ModelCenterViewModel, id: String, onBack: () -> Unit, onTest: () -> Unit) {
  val st by vm.state.collectAsStateWithLifecycle()
  val message by vm.message.collectAsStateWithLifecycle()
  val ctx = LocalContext.current
  val c = Qz.colors
  var confirmDelete by remember { mutableStateOf(false) }
  LaunchedEffect(message) { message?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.consumeMessage() } }
  val s = st
  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("Model details", onBack)
    if (s == null) return@Column
    val startDownload = rememberDownloadStarter(vm, s.notificationsEnabled)
    val cat = s.catalog.firstOrNull { it.id == id }
    val inst = s.installed.firstOrNull { it.id == id || it.catalogId == id }
    if (cat == null && inst == null) {
      EmptyState("Model not found", "It may have been deleted.")
      return@Column
    }
    fun open(url: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { Toast.makeText(ctx, "No app can open this link.", Toast.LENGTH_SHORT).show() }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(cat?.name ?: inst!!.name, style = androidx.compose.material3.MaterialTheme.typography.headlineMedium, color = c.textPrimary)
      Text(cat?.provider ?: inst!!.provider, color = c.textSecondary)
      if (cat != null) {
        if (cat.description.isNotBlank()) GlassCard(Modifier.fillMaxWidth()) { Text("Description", color = c.accent, fontSize = 12.sp); Text(cat.description, color = c.textPrimary, fontSize = 14.sp) }
        GlassCard(Modifier.fillMaxWidth()) {
          Fact("File size", formatBytes(cat.sizeBytes))
          Fact("Format", cat.format)
          Fact("Version (source commit)", cat.version)
          Fact("File", cat.fileName)
          Fact("Source", cat.sourceUrl)
          Fact("License", cat.license)
          Fact("Storage required", "about ${formatBytes((cat.sizeBytes * 1.1).toLong())} free")
          Fact("RAM (documented)", cat.minRamGb?.let { "$it GB" } ?: "not documented")
          Fact("Context length", cat.contextLength?.let { "%,d tokens".format(it) } ?: "not documented")
          Fact("Accelerators", cat.accelerators.joinToString(", ").uppercase())
          Fact("Checksum", cat.sha256 ?: "No trusted checksum in the catalog; the host's published SHA-256 is verified at download time when provided.")
        }
        s.compat[cat.id]?.let { GlassCard(Modifier.fillMaxWidth()) { Text("Compatibility", color = c.accent, fontSize = 12.sp); CompatLine(it) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlineButton("Documentation", { open(cat.sourceUrl) })
          OutlineButton("License", { open(cat.licenseUrl.ifBlank { cat.sourceUrl }) })
        }
      }
      if (inst != null) {
        GlassCard(Modifier.fillMaxWidth()) {
          Fact("Installed size", formatBytes(inst.sizeBytes))
          Fact("Location", "app-private storage")
          inst.sha256?.let { Fact("SHA-256", it) }
          inst.checksumNote?.let { Fact("Verification", it) }
        }
      }
      val dl = cat?.let { s.downloads[it.id] }
      if (cat != null && dl != null) GlassCard(Modifier.fillMaxWidth()) { DownloadPanel(cat, dl, startDownload, vm) }
      // actions
      if (inst != null) {
        val isActive = s.activeId == inst.id
        if (!isActive) GradientButton("Set as active model", { vm.activate(inst.id) }, Modifier.fillMaxWidth(), icon = Icons.Filled.CheckCircle)
        else OutlineButton("Test model", onTest, Modifier.fillMaxWidth(), icon = Icons.Filled.Speed)
        if (cat != null) OutlineButton("Re-download model", { vm.redownload(cat) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Refresh)
        OutlineButton("Delete model", { confirmDelete = true }, Modifier.fillMaxWidth(), danger = true, icon = Icons.Filled.Delete)
      } else if (cat != null && dl == null) {
        GradientButton("Download (${formatBytes(cat.sizeBytes)})", { startDownload(cat) }, Modifier.fillMaxWidth(), enabled = s.compat[cat.id]?.isBlocking != true, icon = Icons.Filled.Download)
      }
    }
    if (confirmDelete && inst != null) {
      AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete ${inst.name}?") },
        text = { Text("The model file is removed from this device. You can download or import it again later.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.delete(inst.id); onBack() }) { Text("Delete", color = c.error) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
      )
    }
  }
}

@Composable
private fun Fact(label: String, value: String) {
  Column(Modifier.padding(vertical = 4.dp)) {
    Text(label, color = Qz.colors.accent, fontSize = 11.sp)
    Text(value, color = Qz.colors.textPrimary, fontSize = 13.sp)
  }
}

@Composable
fun ModelTestScreen(vm: ModelTestViewModel, appVm: AppViewModel, onBack: () -> Unit, onModels: () -> Unit) {
  val state by vm.state.collectAsStateWithLifecycle()
  val active by appVm.activeModel.collectAsStateWithLifecycle()
  var prompt by remember { mutableStateOf("Write one multiple-choice question about the Moon.") }
  val c = Qz.colors
  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("Test model", onBack)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      if (active == null) {
        EmptyState("No active model", "Activate a model first.") { GradientButton("Open Model Center", onModels) }
      } else {
        val rt by appVm.runtimeState.collectAsStateWithLifecycle()
        val gpuOn = (appVm.settings.collectAsStateWithLifecycle().value)?.gpuEnabled == true
        GlassCard(Modifier.fillMaxWidth()) { BackendStatus(active!!, rt, gpuOn) }
        OutlinedTextField(
          prompt, { prompt = it }, label = { Text("Prompt") }, modifier = Modifier.fillMaxWidth(), minLines = 3,
          colors = OutlinedTextFieldDefaults.colors(focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary, focusedBorderColor = c.accent, unfocusedBorderColor = c.glassBorder, cursorColor = c.accent),
        )
        when (val s = state) {
          TestState.Idle -> GradientButton("Run test", { vm.run(prompt) }, Modifier.fillMaxWidth(), enabled = prompt.isNotBlank() && rt !is RuntimeState.Generating)
          TestState.Running -> { GlassCard(Modifier.fillMaxWidth(), glow = true) { Text(if (rt is RuntimeState.Loading) "Loading the model on CPU… the first run can take a minute." else "Generating on-device… CPU inference is slower than GPU.", color = c.textPrimary); Spacer(Modifier.height(8.dp)); androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent, trackColor = c.surfaceHigh) }; OutlineButton("Cancel", vm::cancel, Modifier.fillMaxWidth(), danger = true) }
          is TestState.Done -> {
            GlassCard(Modifier.fillMaxWidth()) { Text("Model output", color = c.accent, fontSize = 12.sp); Text(s.output.ifBlank { "(empty response)" }, color = c.textPrimary); Text("${s.millis} ms", color = c.textSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)) }
            GradientButton("Run again", { vm.run(prompt) }, Modifier.fillMaxWidth())
          }
          is TestState.Failed -> { ErrorBanner(s.message) { vm.run(prompt) } }
        }
      }
    }
  }
}


/** Active model, execution backend and status, with an honest note about CPU/GPU. */
@Composable
fun BackendStatus(model: ModelEntity, runtime: RuntimeState, gpuEnabled: Boolean) {
  val c = Qz.colors
  val planned = com.nexvora.quizlab.ai.BackendPolicy.decide(model.accelerators, gpuEnabled, com.nexvora.quizlab.ai.BackendPolicy.deviceHasOpenCl(), false)
  val mine = when (runtime) {
    is RuntimeState.Loading -> if (runtime.modelId == model.id) runtime else null
    is RuntimeState.Ready -> if (runtime.modelId == model.id) runtime else null
    is RuntimeState.Generating -> if (runtime.modelId == model.id) runtime else null
    is RuntimeState.Failed -> if (runtime.modelId == model.id) runtime else null
    RuntimeState.Idle -> null
  }
  val backend = when (mine) {
    is RuntimeState.Ready -> mine.backend
    is RuntimeState.Generating -> mine.backend
    else -> planned.backend.label
  }
  val (status, col) = when (mine) {
    is RuntimeState.Loading -> "Loading (initializing engine)" to c.accent
    is RuntimeState.Ready -> "Ready" to c.success
    is RuntimeState.Generating -> "Generating" to c.accent
    is RuntimeState.Failed -> "Error" to c.error
    else -> "Idle · loads on first use" to c.textSecondary
  }
  Text("Active Model: ${model.name}", color = c.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
  Text("Execution Backend: $backend", color = c.textPrimary, fontSize = 14.sp)
  Text("Status: $status", color = col, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
  if (mine is RuntimeState.Failed) Text(mine.message, color = c.error, fontSize = 12.sp)
  if (backend == "CPU") {
    Text(
      if (!com.nexvora.quizlab.ai.BackendPolicy.deviceHasOpenCl()) com.nexvora.quizlab.ai.BackendPolicy.GPU_UNAVAILABLE_MESSAGE
      else "Running on CPU (default). GPU is optional and experimental; see Settings.",
      color = c.textSecondary, fontSize = 12.sp,
    )
  }
}
