package com.nexvora.quizlab.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexvora.quizlab.data.QuizEntity
import com.nexvora.quizlab.export.ExportManager
import com.nexvora.quizlab.ui.AnalyticsViewModel
import com.nexvora.quizlab.ui.LibraryFilter
import com.nexvora.quizlab.ui.LibraryItem
import com.nexvora.quizlab.ui.LibraryViewModel
import com.nexvora.quizlab.ui.components.*
import com.nexvora.quizlab.ui.theme.Brand
import com.nexvora.quizlab.ui.theme.Qz
import java.text.DateFormat
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(vm: LibraryViewModel, exports: ExportManager, onOpen: (Long) -> Unit, onGenerate: () -> Unit) {
  val items by vm.items.collectAsStateWithLifecycle()
  val total by vm.totalCount.collectAsStateWithLifecycle()
  val query by vm.query.collectAsStateWithLifecycle()
  val filter by vm.filter.collectAsStateWithLifecycle()
  var renaming by remember { mutableStateOf<QuizEntity?>(null) }
  var deleting by remember { mutableStateOf<QuizEntity?>(null) }
  val c = Qz.colors

  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("My Quizzes", null)
    OutlinedTextField(
      query, { vm.query.value = it }, singleLine = true,
      placeholder = { Text("Search quizzes") },
      leadingIcon = { Icon(Icons.Filled.Search, "Search", tint = c.textSecondary) },
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      colors = OutlinedTextFieldDefaults.colors(focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary, focusedBorderColor = c.accent, unfocusedBorderColor = c.glassBorder, cursorColor = c.accent),
    )
    LazyRow(contentPadding = PaddingValues(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      items(LibraryFilter.entries.toList()) { f -> PillChoice(f.label, filter == f, { vm.filter.value = f }) }
    }
    if (items.isEmpty()) {
      EmptyState(
        if (total == 0) "No saved quizzes" else "No matches",
        if (total == 0) "Generate a quiz with the on-device AI and save it to see it here." else "Try a different search or filter.",
      ) { if (total == 0) GradientButton("Generate a quiz", onGenerate, icon = Icons.Filled.AutoAwesome) }
    } else {
      LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(items, key = { it.quiz.id }) { item ->
          QuizCard(item, vm, exports, onOpen, onRename = { renaming = item.quiz }, onDelete = { deleting = item.quiz })
        }
      }
    }
  }

  renaming?.let { q ->
    var text by remember(q.id) { mutableStateOf(q.title) }
    AlertDialog(
      onDismissRequest = { renaming = null },
      title = { Text("Rename quiz") },
      text = { OutlinedTextField(text, { text = it }, singleLine = true) },
      confirmButton = { TextButton({ vm.rename(q.id, text); renaming = null }, enabled = text.isNotBlank()) { Text("Save") } },
      dismissButton = { TextButton({ renaming = null }) { Text("Cancel") } },
    )
  }
  deleting?.let { q ->
    AlertDialog(
      onDismissRequest = { deleting = null },
      title = { Text("Delete quiz?") },
      text = { Text("\"${q.title}\" and its questions will be removed. Past results stay in your analytics.") },
      confirmButton = { TextButton({ vm.delete(q.id); deleting = null }) { Text("Delete", color = c.error) } },
      dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun QuizCard(item: LibraryItem, vm: LibraryViewModel, exports: ExportManager, onOpen: (Long) -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
  val c = Qz.colors
  val q = item.quiz
  var exportable by remember(q.id, q.updatedAt) { mutableStateOf<com.nexvora.quizlab.export.ExportedQuiz?>(null) }
  androidx.compose.runtime.LaunchedEffect(q.id, q.updatedAt) { exportable = vm.exportable(q.id) }
  val scope = rememberCoroutineScope()
  GlassCard(Modifier.fillMaxWidth()) {
    Text(q.title, color = c.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 2)
    Text(
      "${q.questionCount} questions · ${q.difficulty.lowercase().replaceFirstChar { it.uppercase() }} · ${if (q.language == "BANGLA") "বাংলা" else "English"}",
      color = c.textSecondary, fontSize = 12.sp,
    )
    Text("Saved ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(q.createdAt))}${if (q.generatedBy.isNotBlank()) " · ${q.generatedBy}" else ""}", color = c.textSecondary, fontSize = 12.sp)
    if (item.unfinished != null) {
      Spacer(Modifier.height(6.dp))
      QzBadge("Unfinished · at question ${item.unfinished.currentIndex + 1}", Color(0xFFFFC857))
    }
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      GradientButton(if (item.unfinished != null) "Continue" else "Start", { onOpen(q.id) }, icon = Icons.Filled.PlayArrow)
      if (item.unfinished != null) {
        IconButton({ scope.launch { vm.restart(q.id) { onOpen(q.id) } } }) { Icon(Icons.Filled.Refresh, "Restart quiz from the beginning", tint = c.accent) }
      }
      Spacer(Modifier.weight(1f))
      ExportMenu(exportable, exports, label = "Export")
      IconButton(onRename) { Icon(Icons.Filled.Edit, "Rename quiz", tint = c.textSecondary) }
      IconButton(onDelete) { Icon(Icons.Filled.Delete, "Delete quiz", tint = c.error) }
    }
  }
}

@Composable
fun AnalyticsScreen(vm: AnalyticsViewModel, onOpenResult: (Long) -> Unit) {
  val summary by vm.summary.collectAsStateWithLifecycle()
  val history by vm.history.collectAsStateWithLifecycle()
  val c = Qz.colors
  val s = summary
  Column(Modifier.fillMaxSize()) {
    ScreenTopBar("Analytics", null)
    if (s == null) return@Column
    if (s.totalCompleted == 0) {
      EmptyState("No results yet", "Finish a quiz and your accuracy, subjects and weekly activity will show up here.")
      return@Column
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Stat("Completed", "${s.totalCompleted}", Modifier.weight(1f))
          Stat("Accuracy", "${s.averageAccuracy}%", Modifier.weight(1f))
        }
      }
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Stat("Best score", "${s.bestScore}%", Modifier.weight(1f))
          Stat("Study time", formatClock(s.totalStudySeconds), Modifier.weight(1f))
        }
      }
      item {
        GlassCard(Modifier.fillMaxWidth()) {
          Text("This week", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
          Spacer(Modifier.height(10.dp))
          Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            s.week.forEach { d ->
              Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Text(if (d.attempts > 0) "${d.attempts}" else "", color = c.textSecondary, fontSize = 11.sp)
                val h = ((d.averagePercent ?: 0) * 0.8f).coerceAtLeast(if (d.attempts > 0) 6f else 2f)
                Box(Modifier.size(22.dp, h.dp).clip(RoundedCornerShape(6.dp)).background(if (d.attempts > 0) Brand.Primary else c.surfaceHigh))
                Text(d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2), color = c.textSecondary, fontSize = 11.sp)
              }
            }
          }
          Text("Bar height = average score that day; number = quizzes finished.", color = c.textSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
      }
      item {
        GlassCard(Modifier.fillMaxWidth()) {
          Text("Learning progress (last ${s.trend.size})", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
          Spacer(Modifier.height(8.dp))
          TrendLine(s.trend, Modifier.fillMaxWidth().height(110.dp))
        }
      }
      item {
        GlassCard(Modifier.fillMaxWidth()) {
          Text("Subject performance", color = c.textPrimary, fontWeight = FontWeight.SemiBold)
          Spacer(Modifier.height(8.dp))
          s.subjects.forEach { sub ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("${sub.subject} (${sub.attempts})", color = c.textPrimary, fontSize = 13.sp)
              Text("${sub.averagePercent}%", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            QzLinearProgress(sub.averagePercent / 100f, Modifier.padding(vertical = 6.dp))
          }
        }
      }
      item { SectionTitle("History") }
      items(history.take(30), key = { it.id }) { r ->
        GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenResult(r.id) }) {
          Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(r.quizTitle, color = c.textPrimary, modifier = Modifier.weight(1f), maxLines = 1)
            Text("${r.percentage}%", color = if (r.percentage >= 50) c.success else c.error, fontWeight = FontWeight.Bold)
          }
          Text("${r.correct}/${r.total} · ${formatClock(r.timeSeconds)} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.completedAt))}", color = c.textSecondary, fontSize = 12.sp)
        }
      }
    }
  }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
  GlassCard(modifier) {
    Text(value, color = Qz.colors.accent, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    Text(label, color = Qz.colors.textSecondary, fontSize = 12.sp)
  }
}

@Composable
private fun TrendLine(points: List<Int>, modifier: Modifier) {
  val line = Qz.colors.accent
  val grid = Qz.colors.surfaceHigh
  Canvas(modifier) {
    drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 2f)
    drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
    if (points.isEmpty()) return@Canvas
    val stepX = if (points.size > 1) size.width / (points.size - 1) else 0f
    val path = Path()
    points.forEachIndexed { i, p ->
      val x = if (points.size > 1) stepX * i else size.width / 2
      val y = size.height - (p.coerceIn(0, 100) / 100f) * size.height
      if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
      drawCircle(line, 5f, Offset(x, y))
    }
    drawPath(path, line, style = Stroke(width = 4f, cap = StrokeCap.Round))
  }
}
