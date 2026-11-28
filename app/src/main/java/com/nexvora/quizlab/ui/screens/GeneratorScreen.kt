package com.nexvora.quizlab.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexvora.quizlab.ai.Difficulty
import com.nexvora.quizlab.ai.QuestionMode
import com.nexvora.quizlab.ai.QuestionType
import com.nexvora.quizlab.ai.QuizLanguage
import com.nexvora.quizlab.export.ExportManager
import com.nexvora.quizlab.export.ExportedQuiz
import com.nexvora.quizlab.ui.AppViewModel
import com.nexvora.quizlab.ui.GenState
import com.nexvora.quizlab.ui.GeneratorViewModel
import com.nexvora.quizlab.ui.components.*
import com.nexvora.quizlab.ui.theme.Qz

@Composable
fun GeneratorScreen(
  vm: GeneratorViewModel,
  appVm: AppViewModel,
  exports: ExportManager,
  onBack: () -> Unit,
  onModels: () -> Unit,
  onStartPractice: (Long) -> Unit,
) {
  val form by vm.form.collectAsStateWithLifecycle()
  val state by vm.state.collectAsStateWithLifecycle()
  val saved by vm.savedId.collectAsStateWithLifecycle()
  val settings by appVm.settings.collectAsStateWithLifecycle()
  val active by appVm.activeModel.collectAsStateWithLifecycle()
  val focus = LocalFocusManager.current
  val c = Qz.colors
  LaunchedEffect(settings?.defaultLanguage) { settings?.let { vm.applyDefaultLanguage(it.defaultLanguage) } }

  val fieldColors =
    OutlinedTextFieldDefaults.colors(
      focusedTextColor = c.textPrimary,
      unfocusedTextColor = c.textPrimary,
      focusedBorderColor = c.accent,
      unfocusedBorderColor = c.glassBorder,
      cursorColor = c.accent,
      focusedLabelColor = c.accent,
      unfocusedLabelColor = c.textSecondary,
    )
  val busy = state is GenState.Loading || state is GenState.Generating

  Column(Modifier.fillMaxSize().imePadding()) {
    ScreenTopBar("AI Quiz Generator", onBack)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      OutlinedTextField(
        form.topic, { v -> vm.update { it.copy(topic = v) } },
        label = { Text("Topic or chapter") },
        placeholder = { Text("e.g. Bangladesh Liberation War") },
        modifier = Modifier.fillMaxWidth(), colors = fieldColors, enabled = !busy,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
      )
      OutlinedTextField(
        form.subject, { v -> vm.update { it.copy(subject = v) } },
        label = { Text("Subject (optional)") },
        modifier = Modifier.fillMaxWidth(), colors = fieldColors, enabled = !busy, singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
      )
      Label("Question type")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuestionMode.entries.forEach { m -> PillChoice(m.label, form.mode == m, { vm.update { it.copy(mode = m) } }) }
      }
      Label("Difficulty level")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Difficulty.entries.forEach { d -> PillChoice(d.label, form.difficulty == d, { vm.update { it.copy(difficulty = d) } }) }
      }
      Label("Number of questions")
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        IconButton({ vm.update { it.copy(count = (it.count - 1).coerceAtLeast(1)) } }, enabled = !busy) { Icon(Icons.Filled.Remove, "Fewer questions", tint = c.textPrimary) }
        Text("${form.count}", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = c.textPrimary)
        IconButton({ vm.update { it.copy(count = (it.count + 1).coerceAtMost(30)) } }, enabled = !busy) { Icon(Icons.Filled.Add, "More questions", tint = c.textPrimary) }
        Text("max 30 · small models do best with 5–10", color = c.textSecondary, fontSize = 12.sp)
      }
      Label("Language")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuizLanguage.entries.forEach { l -> PillChoice(l.label, form.language == l, { vm.update { it.copy(language = l) } }) }
      }
      OutlinedTextField(
        form.instructions, { v -> vm.update { it.copy(instructions = v) } },
        label = { Text("Custom instructions (optional)") },
        modifier = Modifier.fillMaxWidth(), colors = fieldColors, enabled = !busy, minLines = 2,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
      )
      if (active == null) {
        GlassCard(Modifier.fillMaxWidth(), onClick = onModels, glow = true) {
          Text("No AI model is active", color = c.error, fontWeight = FontWeight.SemiBold)
          Text("Quizzes are written by an on-device model. Open the Model Center to download or import one.", color = c.textSecondary, fontSize = 13.sp)
        }
      } else {
        Text("Powered by on-device AI · ${active!!.name}", color = c.textSecondary, fontSize = 12.sp)
      }

      when (val s = state) {
        is GenState.Loading -> StatusCard("Loading ${s.modelName} into memory… this can take a while on first use.", null)
        is GenState.Generating -> StatusCard("Writing questions… batch ${(s.done + 1).coerceAtMost(s.total)} of ${s.total}", if (s.total > 0) s.done.toFloat() / s.total else null)
        is GenState.Error -> ErrorBanner(s.message, onRetry = if (s.needsModel) null else vm::generate)
        is GenState.Done -> {
          s.warnings.forEach { Text("⚠ $it", color = c.textSecondary, fontSize = 12.sp) }
          SectionTitle("Generated ${s.questions.size} questions")
          s.questions.forEachIndexed { i, q ->
            GlassCard(Modifier.fillMaxWidth()) {
              Text("${i + 1}. ${q.question}", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
              q.options.forEachIndexed { oi, o ->
                val right = o == q.correctAnswer
                Text("${'A' + oi}) $o${if (right) "  ✓" else ""}", color = if (right) c.success else c.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
              }
              if (q.questionType == QuestionType.SHORT) Text("Expected: ${q.correctAnswer}", color = c.success, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
              if (q.explanation.isNotBlank()) Text(q.explanation, color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
          }
          Spacer(Modifier.height(4.dp))
        }
        GenState.Idle -> Unit
      }
      Spacer(Modifier.height(8.dp))
    }

    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      val done = state as? GenState.Done
      if (busy) {
        OutlineButton("Cancel", vm::cancel, Modifier.fillMaxWidth(), danger = true)
      } else if (done != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          GradientButton("Start Practice", { vm.save(onStartPractice) }, Modifier.weight(1f), icon = Icons.Filled.PlayArrow)
          OutlineButton(if (saved != null) "Saved ✓" else "Save Quiz", { vm.save() }, Modifier.weight(1f), enabled = saved == null, icon = Icons.Filled.Save)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlineButton("Regenerate", { focus.clearFocus(); vm.generate() }, Modifier.weight(1f), icon = Icons.Filled.Refresh)
          ExportMenu(
            ExportedQuiz(title = form.topic.trim().take(60), topic = form.topic.trim(), subject = form.subject.trim(), language = form.language.label, difficulty = form.difficulty.label, questions = done.questions),
            exports, Modifier.weight(1f), label = "Export",
          )
        }
      } else {
        GradientButton("Generate Quiz", { focus.clearFocus(); vm.generate() }, Modifier.fillMaxWidth(), icon = Icons.Filled.AutoAwesome)
      }
    }
  }
}

@Composable
private fun Label(text: String) = Text(text, color = Qz.colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun StatusCard(text: String, fraction: Float?) {
  GlassCard(Modifier.fillMaxWidth(), glow = true) {
    Text(text, color = Qz.colors.textPrimary, fontSize = 14.sp)
    Spacer(Modifier.height(10.dp))
    if (fraction != null) QzLinearProgress(fraction) else androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(), color = Qz.colors.accent, trackColor = Qz.colors.surfaceHigh)
  }
}
