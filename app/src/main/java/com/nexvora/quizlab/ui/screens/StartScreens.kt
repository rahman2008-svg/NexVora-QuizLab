package com.nexvora.quizlab.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexvora.quizlab.ai.RuntimeState
import com.nexvora.quizlab.ui.AppViewModel
import com.nexvora.quizlab.ui.HomeViewModel
import com.nexvora.quizlab.ui.components.*
import com.nexvora.quizlab.ui.theme.Qz
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(appVm: AppViewModel, onReady: (onboardingDone: Boolean) -> Unit) {
  val settings by appVm.settings.collectAsStateWithLifecycle()
  val active by appVm.activeModel.collectAsStateWithLifecycle()
  val t = rememberInfiniteTransition(label = "logo")
  val pulse by t.animateFloat(0.96f, 1.06f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
  val ready = settings != null
  val status =
    when {
      !ready -> "Opening local database…"
      active != null -> "AI engine ready · model: ${active!!.name} (loads on first use)"
      else -> "AI engine ready · no model installed yet"
    }
  LaunchedEffect(ready) {
    if (ready) {
      delay(1300)
      onReady(settings!!.onboardingDone)
    }
  }
  Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    BrandLogo(200.dp, Modifier.scale(pulse))
    Text("NexVora", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Qz.colors.textPrimary)
    Text("QuizLab", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Qz.colors.accent)
    Spacer(Modifier.height(8.dp))
    Text("Create. Practice. Master.", color = Color(0xFFFFC857), fontSize = 15.sp)
    Spacer(Modifier.height(40.dp))
    CircularProgressIndicator(color = Qz.colors.accent, modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
    Spacer(Modifier.height(14.dp))
    Text(status, color = Qz.colors.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
  }
}

private data class Page(val icon: ImageVector, val title: String, val body: String)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onGetStarted: () -> Unit, onOpenModels: () -> Unit) {
  val pages =
    listOf(
      Page(Icons.Filled.AutoAwesome, "AI quiz generation", "Type any topic or chapter. QuizLab writes MCQ, short and true/false questions with explanations, in Bangla or English."),
      Page(Icons.Filled.CloudOff, "Runs offline on your phone", "Questions are written by an AI model stored on your device. No account, no cloud AI service, and your topics never leave the phone."),
      Page(Icons.Filled.Download, "Download a model once", "Pick a compatible model in the Model Center. Files are large (about 0.5–5 GB), so use Wi‑Fi. After that, everything works without internet."),
    )
  val pager = rememberPagerState(pageCount = { pages.size })
  val scope = rememberCoroutineScope()
  Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Spacer(Modifier.height(16.dp))
    BrandLogo(90.dp)
    HorizontalPager(pager, Modifier.weight(1f)) { i ->
      val p = pages[i]
      Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(140.dp).clip(CircleShape).background(Qz.colors.heroGradient), contentAlignment = Alignment.Center) {
          Icon(p.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(64.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text(p.title, style = MaterialTheme.typography.headlineMedium, color = Qz.colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(p.body, color = Qz.colors.textSecondary, textAlign = TextAlign.Center)
      }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      repeat(pages.size) { i ->
        Box(Modifier.size(if (i == pager.currentPage) 22.dp else 8.dp, 8.dp).clip(CircleShape).background(if (i == pager.currentPage) Qz.colors.accent else Qz.colors.surfaceHigh))
      }
    }
    Spacer(Modifier.height(20.dp))
    if (pager.currentPage < pages.lastIndex) {
      GradientButton("Next", { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.fillMaxWidth(), icon = Icons.AutoMirrored.Filled.ArrowForward)
      Spacer(Modifier.height(8.dp))
      OutlineButton("Skip", onGetStarted, Modifier.fillMaxWidth())
    } else {
      GradientButton("Get Started", onGetStarted, Modifier.fillMaxWidth(), icon = Icons.AutoMirrored.Filled.ArrowForward)
      Spacer(Modifier.height(8.dp))
      OutlineButton("Open Model Center", onOpenModels, Modifier.fillMaxWidth(), icon = Icons.Filled.Memory)
    }
  }
}

@Composable
fun HomeScreen(
  vm: HomeViewModel,
  appVm: AppViewModel,
  onGenerate: () -> Unit,
  onLibrary: () -> Unit,
  onAnalytics: () -> Unit,
  onModels: () -> Unit,
  onModelTest: () -> Unit,
  onOpenQuiz: (Long) -> Unit,
) {
  val recent by vm.recent.collectAsStateWithLifecycle()
  val completed by vm.completed.collectAsStateWithLifecycle()
  val unfinished by vm.unfinished.collectAsStateWithLifecycle()
  val active by appVm.activeModel.collectAsStateWithLifecycle()
  val runtime by appVm.runtimeState.collectAsStateWithLifecycle()
  val c = Qz.colors

  LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    item {
      Row(verticalAlignment = Alignment.CenterVertically) {
        BrandLogo(44.dp)
        Column(Modifier.padding(start = 8.dp)) {
          Text("Welcome Back!", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary)
          Text("Let's boost your knowledge today", color = c.textSecondary, fontSize = 13.sp)
        }
      }
    }
    item {
      GlassCard(Modifier.fillMaxWidth(), onClick = onModels) {
        val (label, color) =
          when {
            active == null -> "No AI model active — tap to open the Model Center" to c.error
            runtime is RuntimeState.Loading -> "Loading ${active!!.name}…" to c.accent
            runtime is RuntimeState.Failed -> "${active!!.name} failed to load — tap for details" to c.error
            runtime is RuntimeState.Ready -> "${active!!.name} · loaded (${(runtime as RuntimeState.Ready).backend})" to c.success
            else -> "${active!!.name} · active, loads on first use" to c.success
          }
        Row(verticalAlignment = Alignment.CenterVertically) {
          PulsingDot(color)
          Text(label, color = c.textPrimary, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp))
        }
      }
    }
    item {
      Box(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).background(c.heroGradient).padding(20.dp)) {
        Column {
          Text("AI Quiz Generator", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
          Text("Create smart quizzes with the power of on-device AI", color = Color(0xFFD8D9FF), fontSize = 14.sp, modifier = Modifier.padding(vertical = 6.dp))
          Spacer(Modifier.height(6.dp))
          GradientButton("Start Now", onGenerate, icon = Icons.AutoMirrored.Filled.ArrowForward)
        }
      }
    }
    item {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          HomeTile(Icons.Filled.Quiz, "Practice Test", if (unfinished > 0) "$unfinished unfinished" else "Take a test", Modifier.weight(1f), onLibrary)
          HomeTile(Icons.Filled.Folder, "My Quizzes", "Your library", Modifier.weight(1f), onLibrary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          HomeTile(Icons.Filled.BarChart, "Analytics", "$completed completed", Modifier.weight(1f), onAnalytics)
          HomeTile(Icons.Filled.Memory, "Model Center", "Download models", Modifier.weight(1f), onModels)
        }
      }
    }
    item { SectionTitle("Quick actions") }
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlineButton("New quiz", onGenerate, Modifier.weight(1f), icon = Icons.Filled.AutoAwesome)
        OutlineButton("Test model", onModelTest, Modifier.weight(1f), icon = Icons.Filled.Speed)
      }
    }
    item { SectionTitle("Recent quizzes") }
    if (recent.isEmpty()) {
      item { EmptyState("No quizzes yet", "Generate your first quiz and it will appear here.") { GradientButton("Generate a quiz", onGenerate) } }
    } else {
      items(recent, key = { it.id }) { q ->
        GlassCard(Modifier.fillMaxWidth(), onClick = { onOpenQuiz(q.id) }) {
          Text(q.title, color = c.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1)
          Text("${q.questionCount} questions · ${q.difficulty.lowercase().replaceFirstChar { it.uppercase() }}${if (q.subject.isNotBlank()) " · " + q.subject else ""}", color = c.textSecondary, fontSize = 12.sp)
        }
      }
    }
  }
}

@Composable
private fun HomeTile(icon: ImageVector, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
  GlassCard(modifier, onClick = onClick) {
    Icon(icon, contentDescription = null, tint = Qz.colors.accent, modifier = Modifier.size(28.dp))
    Spacer(Modifier.height(8.dp))
    Text(title, color = Qz.colors.textPrimary, fontWeight = FontWeight.SemiBold)
    Text(sub, color = Qz.colors.textSecondary, fontSize = 12.sp)
  }
}
