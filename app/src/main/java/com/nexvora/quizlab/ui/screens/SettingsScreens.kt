package com.nexvora.quizlab.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexvora.quizlab.AppContainer
import com.nexvora.quizlab.BuildConfig
import com.nexvora.quizlab.ai.QuizLanguage
import com.nexvora.quizlab.data.ThemeMode
import com.nexvora.quizlab.model.formatBytes
import com.nexvora.quizlab.ui.AppViewModel
import com.nexvora.quizlab.ui.ModelCenterViewModel
import com.nexvora.quizlab.ui.components.*
import com.nexvora.quizlab.ui.theme.Qz

@Composable
fun SettingsScreen(appVm: AppViewModel, onModels: () -> Unit, onStorage: () -> Unit, onAbout: () -> Unit, onPrivacy: () -> Unit, onHistory: () -> Unit) {
  val settings by appVm.settings.collectAsStateWithLifecycle()
  val active by appVm.activeModel.collectAsStateWithLifecycle()
  val s = settings ?: return
  var langDialog by remember { mutableStateOf(false) }
  var themeDialog by remember { mutableStateOf(false) }
  var tokenDialog by remember { mutableStateOf(false) }
  var clearDialog by remember { mutableStateOf(false) }
  val c = Qz.colors

  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("Settings", null)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          BrandLogo(48.dp)
          Column(Modifier.padding(start = 10.dp)) {
            Text("NexVora QuizLab", color = c.textPrimary, fontWeight = FontWeight.Bold)
            Text("v${BuildConfig.VERSION_NAME}", color = c.textSecondary, fontSize = 12.sp)
          }
        }
      }
      SettingRow(Icons.Filled.Memory, "Model Management", active?.name ?: "No active model", onModels)
      SettingRow(Icons.Filled.Language, "Default quiz language", s.defaultLanguage.label) { langDialog = true }
      SettingRow(Icons.Filled.Palette, "Theme", s.theme.label) { themeDialog = true }
      GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Notifications, null, tint = c.accent)
          Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("Download alerts", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
            Text("Notify when a model download finishes or fails. (The ongoing progress notification is required by Android while downloading.)", color = c.textSecondary, fontSize = 12.sp)
          }
          Switch(s.notificationsEnabled, { appVm.setNotifications(it) }, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
        }
      }
      GlassCard(Modifier.fillMaxWidth()) {
        val openCl = remember { com.nexvora.quizlab.ai.BackendPolicy.deviceHasOpenCl() }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Speed, null, tint = c.accent)
          Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("GPU acceleration (experimental)", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
            Text(
              if (openCl) "Off by default; inference uses the CPU. If the GPU fails, QuizLab switches back to CPU automatically."
              else com.nexvora.quizlab.ai.BackendPolicy.GPU_UNAVAILABLE_MESSAGE,
              color = c.textSecondary, fontSize = 12.sp,
            )
          }
          Switch(s.gpuEnabled && openCl, { appVm.setGpuEnabled(it) }, enabled = openCl, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
        }
      }
      SettingRow(Icons.Filled.Key, "Hugging Face access token", if (s.hfToken.isBlank()) "Not set — needed for gated models" else "Saved on this device") { tokenDialog = true }
      SettingRow(Icons.Filled.History, "Quiz history", "Results and analytics", onHistory)
      SettingRow(Icons.Filled.Storage, "Storage management", "Models, partial downloads, free space", onStorage)
      SettingRow(Icons.Filled.Delete, "Clear result history", "Removes past results from analytics") { clearDialog = true }
      SettingRow(Icons.Filled.Lock, "Privacy information", "What stays on your device", onPrivacy)
      SettingRow(Icons.Filled.Info, "About application", "Credits and licenses", onAbout)
    }
  }

  if (langDialog) {
    AlertDialog(
      onDismissRequest = { langDialog = false },
      title = { Text("Default quiz language") },
      text = { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { QuizLanguage.entries.forEach { l -> PillChoice(l.label, s.defaultLanguage == l, { appVm.setDefaultLanguage(l); langDialog = false }) } } },
      confirmButton = { TextButton({ langDialog = false }) { Text("Close") } },
    )
  }
  if (themeDialog) {
    AlertDialog(
      onDismissRequest = { themeDialog = false },
      title = { Text("Theme") },
      text = { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ThemeMode.entries.forEach { t -> PillChoice(t.label, s.theme == t, { appVm.setTheme(t); themeDialog = false }) } } },
      confirmButton = { TextButton({ themeDialog = false }) { Text("Close") } },
    )
  }
  if (tokenDialog) {
    var token by remember { mutableStateOf(s.hfToken) }
    AlertDialog(
      onDismissRequest = { tokenDialog = false },
      title = { Text("Hugging Face token") },
      text = {
        Column {
          Text("Some models (for example Gemma) are gated: accept the license on the model's Hugging Face page, then paste a read-access token. It is stored only on this device and sent only to huggingface.co.", fontSize = 13.sp)
          Spacer(Modifier.height(8.dp))
          OutlinedTextField(token, { token = it }, singleLine = true, label = { Text("hf_…") }, visualTransformation = PasswordVisualTransformation())
        }
      },
      confirmButton = { TextButton({ appVm.setHfToken(token); tokenDialog = false }) { Text("Save") } },
      dismissButton = { TextButton({ appVm.setHfToken(""); tokenDialog = false }) { Text("Remove") } },
    )
  }
  if (clearDialog) {
    AlertDialog(
      onDismissRequest = { clearDialog = false },
      title = { Text("Clear result history?") },
      text = { Text("All past quiz results and analytics will be deleted. Saved quizzes are kept.") },
      confirmButton = { TextButton({ appVm.clearHistory(); clearDialog = false }) { Text("Clear", color = c.error) } },
      dismissButton = { TextButton({ clearDialog = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
  GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(icon, null, tint = Qz.colors.accent)
      Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(title, color = Qz.colors.textPrimary, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = Qz.colors.textSecondary, fontSize = 12.sp)
      }
      Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Qz.colors.textSecondary)
    }
  }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
  val c = Qz.colors
  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("About", onBack)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
      BrandLogo(150.dp)
      Text("NexVora QuizLab", style = androidx.compose.material3.MaterialTheme.typography.headlineMedium, color = c.textPrimary)
      Text("Create. Practice. Master.", color = c.accent)
      Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = c.textSecondary, fontSize = 13.sp)
      GlassCard(Modifier.fillMaxWidth()) {
        Text("Developed by Prince AR Abdur Rahman", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
        Text("Published by NexVora Lab's Ofc", color = c.textPrimary)
        Spacer(Modifier.height(6.dp))
        Text("© 2026 NexVora Lab's Ofc. All Rights Reserved.", color = c.textSecondary, fontSize = 12.sp)
      }
      GlassCard(Modifier.fillMaxWidth()) {
        Text("Open-source notices", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
        Text(
          "This app is derived from Google AI Edge Gallery, Copyright 2025 Google LLC, licensed under the Apache License 2.0. It uses the LiteRT-LM runtime for on-device inference. Downloadable AI models are third-party works with their own licenses (shown on each model's page). See LICENSE_NOTICES.md in the source repository.",
          color = c.textSecondary, fontSize = 13.sp,
        )
      }
    }
  }
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
  val c = Qz.colors
  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("Privacy", onBack)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      listOf(
        "No account" to "QuizLab needs no sign-up or login.",
        "On-device AI" to "Quizzes are written by a model running on your phone. Your topics and instructions are never sent to an AI service.",
        "Local storage" to "Quizzes, results and settings are stored in the app's private storage on this device. Nothing is uploaded.",
        "Network use" to "The app connects to the internet only to download a model you choose (from huggingface.co and its file servers) . If you add a Hugging Face token it is sent only to huggingface.co.",
        "No tracking" to "There is no analytics or advertising SDK in this app.",
        "Sharing" to "Exports leave the app only when you choose Share or Save and pick a destination.",
      ).forEach { (t, b) ->
        GlassCard(Modifier.fillMaxWidth()) {
          Text(t, color = c.textPrimary, fontWeight = FontWeight.SemiBold)
          Text(b, color = c.textSecondary, fontSize = 13.sp)
        }
      }
    }
  }
}

@Composable
fun StorageScreen(vm: ModelCenterViewModel, container: AppContainer, onBack: () -> Unit, onModels: () -> Unit) {
  val st by vm.state.collectAsStateWithLifecycle()
  val c = Qz.colors
  var confirm by remember { mutableStateOf<String?>(null) }
  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("Storage", onBack)
    val s = st
    if (s == null) return@Column
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      GlassCard(Modifier.fillMaxWidth()) {
        Text("Device storage", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
        val used = (s.storage.totalBytes - s.storage.freeBytes).coerceAtLeast(0)
        QzLinearProgress(if (s.storage.totalBytes > 0) used.toFloat() / s.storage.totalBytes else 0f, Modifier.padding(vertical = 8.dp))
        Text("${formatBytes(s.storage.freeBytes)} free of ${formatBytes(s.storage.totalBytes)}", color = c.textSecondary, fontSize = 13.sp)
      }
      GlassCard(Modifier.fillMaxWidth()) {
        Text("QuizLab models", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
        Text("Installed models: ${formatBytes(s.storage.modelsBytes)}", color = c.textSecondary, fontSize = 13.sp)
        Text("Partial downloads: ${formatBytes(s.storage.partialBytes)}", color = c.textSecondary, fontSize = 13.sp)
      }
      if (s.installed.isEmpty()) {
        EmptyState("No models installed", "Download or import a model in the Model Center.") { OutlineButton("Open Model Center", onModels) }
      }
      s.installed.forEach { m ->
        GlassCard(Modifier.fillMaxWidth()) {
          Text(m.name, color = c.textPrimary, fontWeight = FontWeight.SemiBold)
          Text(formatBytes(m.sizeBytes), color = c.textSecondary, fontSize = 12.sp)
          Spacer(Modifier.height(8.dp))
          OutlineButton("Delete", { confirm = m.id }, danger = true, icon = Icons.Filled.Delete)
        }
      }
    }
  }
  confirm?.let { id ->
    AlertDialog(
      onDismissRequest = { confirm = null },
      title = { Text("Delete model?") },
      text = { Text("The file is removed from this device. You can download or import it again later.") },
      confirmButton = { TextButton({ vm.delete(id); confirm = null }) { Text("Delete", color = c.error) } },
      dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } },
    )
  }
}
