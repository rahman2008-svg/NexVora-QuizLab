package com.nexvora.quizlab.export

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

/** Renders a quiz to a paginated A4 PDF with Android's PdfDocument. No permissions needed. */
object PdfExporter {
  private const val PAGE_W = 595
  private const val PAGE_H = 842
  private const val MARGIN = 40

  fun write(quiz: ExportedQuiz, includeAnswers: Boolean, out: OutputStream) {
    val doc = PdfDocument()
    val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD }
    val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f }
    val bold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f; typeface = Typeface.DEFAULT_BOLD }
    val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = 0xFF555555.toInt() }
    val width = PAGE_W - MARGIN * 2

    var pageNo = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
    var y = MARGIN.toFloat()

    fun newPage() {
      doc.finishPage(page)
      pageNo++
      page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
      y = MARGIN.toFloat()
    }

    fun block(text: String, paint: TextPaint, indent: Int = 0, gap: Int = 4) {
      val layout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width - indent)
          .setAlignment(Layout.Alignment.ALIGN_NORMAL)
          .build()
      if (y + layout.height > PAGE_H - MARGIN) newPage()
      page.canvas.save()
      page.canvas.translate((MARGIN + indent).toFloat(), y)
      layout.draw(page.canvas)
      page.canvas.restore()
      y += layout.height + gap
    }

    block(quiz.title, title, gap = 8)
    block("Topic: ${quiz.topic}", body)
    if (quiz.subject.isNotBlank()) block("Subject: ${quiz.subject}", body)
    block("Difficulty: ${quiz.difficulty}  |  Language: ${quiz.language}  |  Questions: ${quiz.questions.size}", small, gap = 12)

    quiz.questions.forEachIndexed { i, q ->
      block("${i + 1}. ${q.question}", bold, gap = 4)
      if (q.options.isNotEmpty()) {
        q.options.forEachIndexed { oi, o -> block("${'A' + oi}) $o", body, indent = 16, gap = 2) }
      }
      if (includeAnswers) {
        block("Answer: ${q.correctAnswer}", body, indent = 16, gap = 2)
        if (q.explanation.isNotBlank()) block("Explanation: ${q.explanation}", small, indent = 16, gap = 2)
      }
      y += 8
    }
    block("Created with NexVora QuizLab", small)
    doc.finishPage(page)
    doc.writeTo(out)
    doc.close()
  }
}
