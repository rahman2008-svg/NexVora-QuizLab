package com.nexvora.quizlab.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Turns raw LLM text into validated [GeneratedQuestion]s. Never invents questions: anything that
 * cannot be validated is rejected with a reason.
 */
object QuizParser {
  private val json = Json { isLenient = true; ignoreUnknownKeys = true }

  /** Removes <think>…</think> blocks and markdown code fences, then slices the outermost JSON. */
  fun extractJson(raw: String): String? {
    var t = raw
    t = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE).replace(t, "")
    t = t.replace("```json", "").replace("```JSON", "").replace("```", "")
    val firstObj = t.indexOf('{')
    val firstArr = t.indexOf('[')
    val start =
      when {
        firstObj < 0 && firstArr < 0 -> return null
        firstObj < 0 -> firstArr
        firstArr < 0 -> firstObj
        else -> minOf(firstObj, firstArr)
      }
    val open = t[start]
    val close = if (open == '{') '}' else ']'
    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until t.length) {
      val c = t[i]
      if (inString) {
        if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') inString = false
        continue
      }
      when (c) {
        '"' -> inString = true
        open -> depth++
        close -> {
          depth--
          if (depth == 0) return t.substring(start, i + 1)
        }
      }
    }
    return null
  }

  fun parse(
    raw: String,
    language: QuizLanguage,
    difficulty: Difficulty,
    fallbackType: QuestionType? = null,
  ): ParseResult {
    val slice =
      extractJson(raw) ?: return ParseResult(emptyList(), listOf("The model returned no JSON."))
    val root =
      try {
        json.parseToJsonElement(slice)
      } catch (e: Exception) {
        return ParseResult(emptyList(), listOf("The model returned malformed JSON."))
      }
    val items: List<JsonElement> =
      when (root) {
        is JsonArray -> root
        is JsonObject ->
          (root["questions"] as? JsonArray)
            ?: (root["quiz"] as? JsonArray)
            ?: return ParseResult(emptyList(), listOf("JSON has no \"questions\" array."))
        else -> return ParseResult(emptyList(), listOf("Unexpected JSON shape."))
      }
    val ok = mutableListOf<GeneratedQuestion>()
    val bad = mutableListOf<String>()
    val seen = HashSet<String>()
    items.forEachIndexed { i, el ->
      val obj = el as? JsonObject
      if (obj == null) {
        bad += "Item ${i + 1}: not an object."
        return@forEachIndexed
      }
      when (val r = validate(obj, language, difficulty, fallbackType)) {
        is Validation.Ok -> {
          val key = r.q.question.lowercase().filter { it.isLetterOrDigit() }
          if (seen.add(key)) ok += r.q else bad += "Item ${i + 1}: duplicate question."
        }
        is Validation.Bad -> bad += "Item ${i + 1}: ${r.reason}"
      }
    }
    return ParseResult(ok, bad)
  }

  sealed interface Validation {
    data class Ok(val q: GeneratedQuestion) : Validation
    data class Bad(val reason: String) : Validation
  }

  private fun JsonObject.str(vararg keys: String): String? {
    for (k in keys) {
      val v = this[k]
      if (v is JsonPrimitive) return v.contentOrNull?.trim()
    }
    return null
  }

  private fun parseType(s: String?): QuestionType? {
    val n = s?.lowercase()?.filter { it.isLetter() } ?: return null
    return when {
      n.startsWith("mcq") || n.contains("multiple") -> QuestionType.MCQ
      n.contains("truefalse") || n == "tf" || n.contains("boolean") -> QuestionType.TRUE_FALSE
      n.contains("short") || n.contains("open") || n.contains("fill") -> QuestionType.SHORT
      else -> null
    }
  }

  fun parseBool(s: String): Boolean? {
    val n = s.trim().lowercase().trimEnd('.', '!')
    return when (n) {
      "true", "t", "yes", "সত্য", "সঠিক", "হ্যাঁ" -> true
      "false", "f", "no", "মিথ্যা", "ভুল", "না" -> false
      else -> null
    }
  }

  fun validate(
    obj: JsonObject,
    language: QuizLanguage,
    difficulty: Difficulty,
    fallbackType: QuestionType?,
  ): Validation {
    val question = obj.str("question", "q", "prompt", "text")
    if (question.isNullOrBlank()) return Validation.Bad("missing question text.")
    val answerRaw = obj.str("correctAnswer", "correct_answer", "answer", "expectedAnswer")
    val explanation = obj.str("explanation", "reason", "rationale").orEmpty()
    val optionsEl = obj["options"] ?: obj["choices"]
    val options =
      (optionsEl as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
        ?.map { stripOptionPrefix(it) }
        .orEmpty()
    val type: QuestionType =
      parseType(obj.str("type", "questionType", "question_type"))
        ?: fallbackType
        ?: (if (options.size >= 2) QuestionType.MCQ else QuestionType.SHORT)
    if (answerRaw.isNullOrBlank()) return Validation.Bad("missing correct answer.")

    return when (type) {
      QuestionType.MCQ -> {
        if (options.size < 2) return Validation.Bad("MCQ needs at least 2 options.")
        if (options.any { it.isBlank() }) return Validation.Bad("MCQ has an empty option.")
        if (options.map { it.lowercase() }.toSet().size != options.size)
          return Validation.Bad("MCQ has duplicate options.")
        val resolved =
          resolveMcqAnswer(answerRaw, options)
            ?: return Validation.Bad("correct answer does not match any option.")
        Validation.Ok(
          GeneratedQuestion(question, options, resolved, explanation, difficulty, language, type)
        )
      }
      QuestionType.TRUE_FALSE -> {
        val b = parseBool(answerRaw) ?: return Validation.Bad("true/false answer not recognised.")
        Validation.Ok(
          GeneratedQuestion(
            question,
            listOf("True", "False"),
            if (b) "True" else "False",
            explanation,
            difficulty,
            language,
            type,
          )
        )
      }
      QuestionType.SHORT ->
        Validation.Ok(
          GeneratedQuestion(question, emptyList(), answerRaw, explanation, difficulty, language, type)
        )
    }
  }

  private fun stripOptionPrefix(s: String): String =
    s.replace(Regex("^\\(?[A-Fa-f][).:]\\s+"), "").trim()

  /** Accepts the option text, its letter ("B", "b)"), or a 1-based number. */
  fun resolveMcqAnswer(answer: String, options: List<String>): String? {
    val a = answer.trim()
    options.firstOrNull { it.equals(a, ignoreCase = true) }?.let { return it }
    val letter = a.trimEnd(')', '.', ':').trim().trimStart('(')
    if (letter.length == 1 && letter[0].lowercaseChar() in 'a'..'f') {
      val idx = letter[0].lowercaseChar() - 'a'
      if (idx in options.indices) return options[idx]
    }
    val n = letter.toIntOrNull()
    if (n != null && n in 1..options.size) return options[n - 1]
    val stripped = stripOptionPrefix(a)
    return options.firstOrNull { it.equals(stripped, ignoreCase = true) }
  }
}
