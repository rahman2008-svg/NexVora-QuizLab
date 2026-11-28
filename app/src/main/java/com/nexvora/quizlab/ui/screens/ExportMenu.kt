package com.nexvora.quizlab.ui.screens

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nexvora.quizlab.export.ExportFormat
import com.nexvora.quizlab.export.ExportManager
import com.nexvora.quizlab.export.ExportedQuiz
import com.nexvora.quizlab.ui.components.OutlineButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Button + menu: share through the Android Sharesheet or save TXT/JSON/PDF to a chosen location. */
@Composable
fun ExportMenu(quiz: ExportedQuiz?, exports: ExportManager, modifier: Modifier = Modifier, label: String = "Export / Share") {
  val ctx = LocalContext.current
  val scope = rememberCoroutineScope()
  var open by remember { mutableStateOf(false) }

  val txt = rememberDocSaver(ctx, exports, scope, { quiz }, ExportFormat.TXT)
  val json = rememberDocSaver(ctx, exports, scope, { quiz }, ExportFormat.JSON)
  val pdf = rememberDocSaver(ctx, exports, scope, { quiz }, ExportFormat.PDF)

  fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()

  OutlineButton(label, { open = true }, modifier, enabled = quiz != null, icon = Icons.Filled.Share)
  DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
    ExportFormat.entries.forEach { f ->
      DropdownMenuItem(
        text = { Text("Share as ${f.label}") },
        onClick = {
          open = false
          val q = quiz ?: return@DropdownMenuItem
          scope.launch {
            try {
              val intent = withContext(Dispatchers.IO) { exports.shareIntent(q, f) }
              ctx.startActivity(intent)
            } catch (e: Exception) {
              toast("Could not share: ${e.message}")
            }
          }
        },
      )
    }
    ExportFormat.entries.forEach { f ->
      DropdownMenuItem(
        text = { Text("Save ${f.label} to device…") },
        onClick = {
          open = false
          val q = quiz ?: return@DropdownMenuItem
          val name = "${exports.safeName(q.title)}.${f.extension}"
          when (f) {
            ExportFormat.TXT -> txt.launch(name)
            ExportFormat.JSON -> json.launch(name)
            ExportFormat.PDF -> pdf.launch(name)
          }
        },
      )
    }
  }
}

@Composable
private fun rememberDocSaver(
  ctx: Context,
  exports: ExportManager,
  scope: kotlinx.coroutines.CoroutineScope,
  quiz: () -> ExportedQuiz?,
  format: ExportFormat,
) =
  rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri: Uri? ->
    val q = quiz()
    if (uri != null && q != null) {
      scope.launch {
        try {
          withContext(Dispatchers.IO) { exports.writeToUri(uri, q, format) }
          Toast.makeText(ctx, "Saved ${format.label}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
          Toast.makeText(ctx, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
      }
    }
  }
