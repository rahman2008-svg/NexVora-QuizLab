package com.nexvora.quizlab.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexvora.quizlab.ai.GeneratedQuestion
import com.nexvora.quizlab.ai.QuestionType
import com.nexvora.quizlab.quiz.AnswerRecord
import com.nexvora.quizlab.quiz.Scoring
import com.nexvora.quizlab.ui.PlayerState
import com.nexvora.quizlab.ui.PlayerViewModel
import com.nexvora.quizlab.ui.ResultViewModel
import com.nexvora.quizlab.ui.components.*
import com.nexvora.quizlab.ui.theme.Qz

fun formatClock(totalSeconds: Long): String {
  val h = totalSeconds / 3600
  val m = (totalSeconds % 3600) / 60
  val s = totalSeconds % 60
  return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Shows True/False in the quiz language label while the stored value stays "True"/"False". */
private fun optionLabel(q: GeneratedQuestion, option: String): String =
  if (q.questionType == QuestionType.TRUE_FALSE && q.language == com.nexvora.quizlab.ai.QuizLanguage.BANGLA)
    if (option == "True") "সত্য" else "মিথ্যা"
  else option

@Composable
fun PlayerScreen(vm: PlayerViewModel, onExit: () -> Unit, onFinished: (Long) -> Unit) {
  val state by vm.state.collectAsStateWithLifecycle()
  var confirmSubmit by remember { mutableStateOf(false) }
  var confirmExit by remember { mutableStateOf(false) }
  val c = Qz.colors

  when (val s = state) {
    PlayerState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Loading quiz…", color = c.textSecondary) }
    is PlayerState.Missing -> Column(Modifier.fillMaxSize()) {
      ScreenTopBar("Quiz", onExit)
      EmptyState("Quiz unavailable", s.message) { OutlineButton("Go back", onExit) }
    }
    is PlayerState.Finished -> LaunchedEffect(s.resultId) { onFinished(s.resultId) }
    is PlayerState.Active -> {
      BackHandler { confirmExit = true }
      val q = s.questions[s.index]
      val rec = s.answers[s.index]
      Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Timer, contentDescription = "Elapsed time", tint = c.accent, modifier = Modifier.size(20.dp))
          Text(" ${formatClock(s.elapsedSeconds)}", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
          Spacer(Modifier.weight(1f))
          Text("${s.index + 1} / ${s.questions.size}", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
        }
        QzLinearProgress((s.index + 1f) / s.questions.size, Modifier.padding(horizontal = 16.dp))
        QuestionStrip(s.questions, s.answers, s.index, vm::goTo)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          GlassCard(Modifier.fillMaxWidth(), glow = true) {
            Text(q.questionType.label, color = c.accent, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text(q.question, color = c.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
          }
          if (q.questionType == QuestionType.SHORT) {
            ShortAnswer(q, rec, s.index in s.revealedShort, onType = { vm.typeShort(s.index, it) }, onReveal = { vm.revealShort(s.index) }, onGrade = { vm.gradeShort(s.index, it) })
          } else {
            q.options.forEachIndexed { i, o ->
              OptionRow('A' + i, optionLabel(q, o), selected = rec?.answer == o) { vm.select(s.index, o) }
            }
          }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlineButton("Previous", { vm.goTo(s.index - 1) }, Modifier.weight(1f), enabled = s.index > 0, icon = Icons.AutoMirrored.Filled.ArrowBack)
          if (s.index < s.questions.lastIndex) {
            GradientButton("Next", { vm.goTo(s.index + 1) }, Modifier.weight(1f), icon = Icons.AutoMirrored.Filled.ArrowForward)
          } else {
            GradientButton("Submit", { confirmSubmit = true }, Modifier.weight(1f), icon = Icons.Filled.Check)
          }
        }
        if (s.index < s.questions.lastIndex) {
          TextButton({ confirmSubmit = true }, Modifier.align(Alignment.CenterHorizontally)) { Text("Submit quiz", color = c.accent) }
        }
      }
      if (confirmSubmit) {
        val left = vm.unanswered()
        AlertDialog(
          onDismissRequest = { confirmSubmit = false },
          title = { Text("Submit quiz?") },
          text = { Text(if (left > 0) "$left question(s) are unanswered and will count as skipped." else "You answered every question.") },
          confirmButton = { TextButton({ confirmSubmit = false; vm.submit() }) { Text("Submit") } },
          dismissButton = { TextButton({ confirmSubmit = false }) { Text("Keep working") } },
        )
      }
      if (confirmExit) {
        AlertDialog(
          onDismissRequest = { confirmExit = false },
          title = { Text("Leave this quiz?") },
          text = { Text("Your answers and time are saved. You can continue later from the Library.") },
          confirmButton = { TextButton({ confirmExit = false; vm.persist(); onExit() }) { Text("Save & leave") } },
          dismissButton = { TextButton({ confirmExit = false }) { Text("Stay") } },
        )
      }
    }
  }
}

@Composable
private fun QuestionStrip(questions: List<GeneratedQuestion>, answers: Map<Int, AnswerRecord>, current: Int, onGo: (Int) -> Unit) {
  val c = Qz.colors
  val list = rememberLazyListState()
  LaunchedEffect(current) { list.animateScrollToItem((current - 2).coerceAtLeast(0)) }
  LazyRow(state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    itemsIndexed(questions) { i, q ->
      val answered = Scoring.isAnswered(q, answers[i])
      val bg = when { i == current -> c.accent; answered -> c.primaryTint(); else -> c.surfaceHigh }
      Box(
        Modifier.size(36.dp).clip(CircleShape).background(bg).clickable { onGo(i) }
          .semantics { contentDescription = "Question ${i + 1}${if (answered) ", answered" else ""}" },
        contentAlignment = Alignment.Center,
      ) { Text("${i + 1}", color = if (i == current) Color.Black else c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
    }
  }
}

private fun com.nexvora.quizlab.ui.theme.QzColors.primaryTint(): Color = com.nexvora.quizlab.ui.theme.Brand.Primary.copy(alpha = 0.6f)

@Composable
private fun OptionRow(letter: Char, text: String, selected: Boolean, onClick: () -> Unit) {
  val c = Qz.colors
  val shape = RoundedCornerShape(16.dp)
  Row(
    Modifier.fillMaxWidth().clip(shape)
      .background(if (selected) com.nexvora.quizlab.ui.theme.Brand.Primary.copy(alpha = 0.25f) else c.surface)
      .border(1.dp, if (selected) c.accent else c.glassBorder, shape)
      .clickable(onClick = onClick)
      .semantics { contentDescription = "Option $letter: $text${if (selected) ", selected" else ""}" }
      .padding(14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(Modifier.size(32.dp).clip(CircleShape).background(if (selected) c.accent else c.surfaceHigh), Alignment.Center) {
      Text("$letter", color = if (selected) Color.Black else c.textPrimary, fontWeight = FontWeight.Bold)
    }
    Text(text, color = c.textPrimary, modifier = Modifier.padding(start = 12.dp).weight(1f))
  }
}

@Composable
private fun ShortAnswer(q: GeneratedQuestion, rec: AnswerRecord?, revealed: Boolean, onType: (String) -> Unit, onReveal: () -> Unit, onGrade: (Boolean) -> Unit) {
  val c = Qz.colors
  OutlinedTextField(
    rec?.answer.orEmpty(), onType, label = { Text("Your answer") }, modifier = Modifier.fillMaxWidth(), minLines = 3,
    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary, focusedBorderColor = c.accent, unfocusedBorderColor = c.glassBorder, cursorColor = c.accent, focusedLabelColor = c.accent, unfocusedLabelColor = c.textSecondary),
  )
  if (!revealed) {
    OutlineButton("Reveal expected answer", onReveal, Modifier.fillMaxWidth())
  } else {
    GlassCard(Modifier.fillMaxWidth()) {
      Text("Expected answer", color = c.accent, fontSize = 12.sp)
      Text(q.correctAnswer, color = c.textPrimary)
      Spacer(Modifier.height(8.dp))
      Text("Free-text answers can't be auto-graded. Mark your own answer:", color = c.textSecondary, fontSize = 12.sp)
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillChoice("I was right", rec?.selfCorrect == true, { onGrade(true) })
        PillChoice("I was wrong", rec?.selfCorrect == false, { onGrade(false) })
      }
    }
  }
}

@Composable
fun ResultScreen(vm: ResultViewModel, onClose: () -> Unit, onRetry: (Long) -> Unit) {
  val detail by vm.detail.collectAsStateWithLifecycle()
  val missing by vm.missing.collectAsStateWithLifecycle()
  var showReview by remember { mutableStateOf(false) }
  val c = Qz.colors
  BackHandler(onBack = onClose)
  val d = detail
  if (missing) {
    Column(Modifier.fillMaxSize()) { ScreenTopBar("Result", onClose); EmptyState("Result not found", "It may have been cleared from history.") }
    return
  }
  if (d == null) {
    Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Loading…", color = c.textSecondary) }
    return
  }
  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("Quiz Completed", onClose)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Icon(Icons.Filled.EmojiEvents, null, tint = Color(0xFFFFC857), modifier = Modifier.size(72.dp))
      Text(d.result.quizTitle, color = c.textSecondary, textAlign = TextAlign.Center)
      Text("Your Score", color = c.textPrimary, fontSize = 16.sp)
      Text("${d.score.percentage}%", color = if (d.score.percentage >= 50) c.success else c.error, fontSize = 56.sp, fontWeight = FontWeight.Bold)
      Text("${d.score.correct} / ${d.score.total}", color = c.textSecondary)
      GlassCard(Modifier.fillMaxWidth()) {
        StatRow("Correct", "${d.score.correct}", c.success)
        StatRow("Incorrect", "${d.score.incorrect}", c.error)
        StatRow("Skipped", "${d.score.skipped}", c.textSecondary)
        StatRow("Time taken", formatClock(d.result.timeSeconds), c.accent)
      }
      QzBadge("Result saved to your history", c.success)
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        GradientButton(if (showReview) "Hide Details" else "View Details", { showReview = !showReview }, Modifier.weight(1f))
        OutlineButton("Try Again", { vm.restart(onRetry) }, Modifier.weight(1f), enabled = d.quiz != null, icon = Icons.Filled.Refresh)
      }
      if (showReview) {
        val quiz = d.quiz
        if (quiz == null) Text("The quiz was deleted, so answer review is unavailable.", color = c.textSecondary)
        else quiz.questions.forEachIndexed { i, q ->
          val a = d.answers[i]
          val answered = Scoring.isAnswered(q, a)
          val ok = Scoring.isCorrect(q, a)
          GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(if (ok) Icons.Filled.Check else Icons.Filled.Close, null, tint = if (ok) c.success else c.error)
              Text(" ${i + 1}. ${if (!answered) "Skipped" else if (ok) "Correct" else "Incorrect"}", color = if (ok) c.success else c.error, fontWeight = FontWeight.SemiBold)
            }
            Text(q.question, color = c.textPrimary, modifier = Modifier.padding(vertical = 6.dp))
            if (answered && !ok) Text("Your answer: ${a?.answer.orEmpty().ifBlank { "—" }}", color = c.error, fontSize = 13.sp)
            Text("Correct answer: ${q.correctAnswer}", color = c.success, fontSize = 13.sp)
            Text(if (q.explanation.isBlank()) "No explanation was provided by the model." else q.explanation, color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
          }
        }
      }
    }
    Box(Modifier.padding(16.dp)) { OutlineButton("Done", onClose, Modifier.fillMaxWidth()) }
  }
}

@Composable
private fun StatRow(label: String, value: String, color: Color) {
  Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, color = Qz.colors.textPrimary)
    Text(value, color = color, fontWeight = FontWeight.Bold)
  }
}
