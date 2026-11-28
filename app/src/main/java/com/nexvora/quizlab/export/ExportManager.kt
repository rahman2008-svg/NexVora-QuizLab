package com.nexvora.quizlab.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

enum class ExportFormat(val label: String, val extension: String, val mime: String) {
  TXT("TXT", "txt", "text/plain"),
  JSON("JSON", "json", "application/json"),
  PDF("PDF", "pdf", "application/pdf"),
}

class ExportManager(private val context: Context) {

  fun safeName(title: String): String =
    title.replace(Regex("[^\\p{L}\\p{N}._-]+"), "_").trim('_').take(60).ifBlank { "quiz" }

  fun bytes(quiz: ExportedQuiz, format: ExportFormat, includeAnswers: Boolean = true, out: java.io.OutputStream) {
    when (format) {
      ExportFormat.TXT -> out.write(ExportFormatter.toText(quiz, includeAnswers).toByteArray(Charsets.UTF_8))
      ExportFormat.JSON -> out.write(ExportFormatter.toJson(quiz).toByteArray(Charsets.UTF_8))
      ExportFormat.PDF -> PdfExporter.write(quiz, includeAnswers, out)
    }
  }

  /** Writes to the app cache and returns a content:// Uri for sharing. */
  fun writeToCache(quiz: ExportedQuiz, format: ExportFormat, includeAnswers: Boolean = true): Uri {
    val dir = File(context.cacheDir, "exports").also { it.mkdirs() }
    val file = File(dir, "${safeName(quiz.title)}.${format.extension}")
    file.outputStream().use { bytes(quiz, format, includeAnswers, it) }
    return FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
  }

  /** Writes to a SAF document the user chose with the system file picker. */
  fun writeToUri(uri: Uri, quiz: ExportedQuiz, format: ExportFormat, includeAnswers: Boolean = true) {
    context.contentResolver.openOutputStream(uri)?.use { bytes(quiz, format, includeAnswers, it) }
      ?: error("Could not open the destination file.")
  }

  fun shareIntent(quiz: ExportedQuiz, format: ExportFormat): Intent {
    val uri = writeToCache(quiz, format)
    val send =
      Intent(Intent.ACTION_SEND).apply {
        type = format.mime
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, quiz.title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    return Intent.createChooser(send, "Share quiz")
  }

  fun shareTextIntent(quiz: ExportedQuiz): Intent {
    val send =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, quiz.title)
        putExtra(Intent.EXTRA_TEXT, ExportFormatter.toText(quiz, includeAnswers = true))
      }
    return Intent.createChooser(send, "Share quiz")
  }
}
