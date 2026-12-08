package com.example.ai

import android.util.Log
import com.example.model.ChatMessageEntity
import com.example.model.GeneratedPdfSummary
import com.example.model.GeneratedQuestionBank
import com.example.model.GeneratedQuiz
import com.example.model.GeneratedStudyPlan
import com.example.model.ImportantQuestionItem
import com.example.model.LanguageMode
import com.example.model.McqQuestion
import com.example.model.QuizDifficulty
import com.example.model.StudyTaskItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "SmartLearnAiRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class SmartLearnAiRepository {

    private val tutorInstruction = content {
        text(
            "You are SmartLearn AI, an encouraging, crystal-clear academic tutor for college and school students. " +
                "Provide accurate, well-structured explanations with key definitions, formulas or examples, and concise revision takeaways. " +
                "When asked for Tamil or Bilingual explanations, write natural academic Tamil in Tamil script."
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            systemInstruction = tutorInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            systemInstruction = tutorInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private val pdfSummarySchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Concise academic title for the PDF notes"),
            "summary" to Schema.string(description = "Comprehensive structured summary of the PDF document"),
            "keyPoints" to Schema.array(
                items = Schema.string(),
                description = "Up to 8 essential revision bullet points from the document"
            )
        )
    )

    private fun pdfSummaryConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = pdfSummarySchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryPdfSummaryModel by lazy {
        Firebase.ai.generativeModel(PRIMARY_MODEL, generationConfig = pdfSummaryConfig(ThinkingLevel.LOW))
    }
    private val fallbackPdfSummaryModel by lazy {
        Firebase.ai.generativeModel(FALLBACK_MODEL, generationConfig = pdfSummaryConfig(ThinkingLevel.MINIMAL))
    }

    private val quizSchema = Schema.obj(
        properties = mapOf(
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "question" to Schema.string(description = "Clear multiple choice question stem"),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "Exactly 4 answer choices"
                        ),
                        "correctIndex" to Schema.integer(description = "0-based index (0..3) of the correct option"),
                        "explanation" to Schema.string(description = "Clear explanation of why the correct option is right")
                    )
                ),
                description = "Generated MCQ items"
            )
        )
    )

    private fun quizConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = quizSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryQuizModel by lazy {
        Firebase.ai.generativeModel(PRIMARY_MODEL, generationConfig = quizConfig(ThinkingLevel.LOW))
    }
    private val fallbackQuizModel by lazy {
        Firebase.ai.generativeModel(FALLBACK_MODEL, generationConfig = quizConfig(ThinkingLevel.MINIMAL))
    }

    private val importantQuestionsSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "category" to Schema.string(description = "Short Answer, Essay, or Viva"),
                        "marks" to Schema.string(description = "Suggested exam marks weight, e.g. 2 Marks or 8 Marks"),
                        "question" to Schema.string(description = "Exam-important question"),
                        "answer" to Schema.string(description = "Clear model answer"),
                        "examTip" to Schema.string(description = "Key scoring tip or formula to highlight")
                    )
                ),
                description = "Categorized exam-ready important questions"
            )
        )
    )

    private fun importantQuestionsConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = importantQuestionsSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryQuestionsModel by lazy {
        Firebase.ai.generativeModel(PRIMARY_MODEL, generationConfig = importantQuestionsConfig(ThinkingLevel.LOW))
    }
    private val fallbackQuestionsModel by lazy {
        Firebase.ai.generativeModel(FALLBACK_MODEL, generationConfig = importantQuestionsConfig(ThinkingLevel.MINIMAL))
    }

    private val studyPlanSchema = Schema.obj(
        properties = mapOf(
            "overview" to Schema.string(description = "Motivating strategy overview for the student's study plan"),
            "tasks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "dayLabel" to Schema.string(description = "Day label such as Day 1 or Day 2"),
                        "title" to Schema.string(description = "Specific study topic and revision action"),
                        "durationMinutes" to Schema.integer(description = "Duration in minutes between 15 and 240")
                    )
                ),
                description = "Actionable daily study tasks"
            )
        )
    )

    private fun studyPlanConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = studyPlanSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryStudyPlanModel by lazy {
        Firebase.ai.generativeModel(PRIMARY_MODEL, generationConfig = studyPlanConfig(ThinkingLevel.LOW))
    }
    private val fallbackStudyPlanModel by lazy {
        Firebase.ai.generativeModel(FALLBACK_MODEL, generationConfig = studyPlanConfig(ThinkingLevel.MINIMAL))
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamChatReply(
        historyMessages: List<ChatMessageEntity>,
        userQuestion: String,
        subject: String,
        languageMode: LanguageMode,
        onChunk: (String) -> Unit
    ): String {
        val history: List<Content> = historyMessages.takeLast(12).map { msg ->
            content(role = if (msg.role == "USER") "user" else "model") {
                text(msg.text)
            }
        }
        val promptText = buildString {
            appendLine("Subject Context: ${subject.ifBlank { "General Academics" }}")
            appendLine("Language Instruction: ${languageMode.promptDirective}")
            appendLine()
            append("Student Question: $userQuestion")
        }
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(promptText).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString().trim()
        }
    }

    suspend fun explainTextInLanguage(
        sourceText: String,
        targetLanguage: LanguageMode
    ): String {
        val prompt = "${targetLanguage.promptDirective}\n\nTranslate and clearly explain the following study content for a student:\n\n$sourceText"
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString().trim()
        }
    }

    suspend fun summarizePdf(
        pdfBytes: ByteArray,
        fileName: String,
        languageMode: LanguageMode
    ): GeneratedPdfSummary {
        val promptContent = content {
            inlineData(pdfBytes, "application/pdf")
            text(
                "Analyze this student study PDF ($fileName). ${languageMode.promptDirective} " +
                    "Return a JSON object with 'title', a thorough well-structured 'summary', and 5 to 8 concise 'keyPoints' for exam revision."
            )
        }
        val jsonString = runWithFallback(primaryPdfSummaryModel, fallbackPdfSummaryModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        val json = JSONObject(jsonString)
        val title = json.optString("title", fileName.removeSuffix(".pdf")).ifBlank { fileName }
        val summary = json.optString("summary", "").trim()
        val keyPointsArray = json.optJSONArray("keyPoints")
        val keyPoints = if (keyPointsArray != null) {
            (0 until keyPointsArray.length()).mapNotNull { idx ->
                keyPointsArray.optString(idx).trim().takeIf { it.isNotEmpty() }
            }
        } else emptyList()
        if (summary.isBlank()) throw IllegalStateException("AI returned an empty PDF summary.")
        return GeneratedPdfSummary(
            title = title,
            summary = summary,
            keyPoints = keyPoints
        )
    }

    suspend fun generateMcqQuiz(
        topic: String,
        questionCount: Int,
        difficulty: QuizDifficulty,
        languageMode: LanguageMode,
        pdfBytes: ByteArray? = null
    ): GeneratedQuiz {
        val count = questionCount.coerceIn(3, 10)
        val promptText = buildString {
            append("Generate exactly $count high-quality academic MCQ questions ")
            if (pdfBytes != null) {
                append("based strictly on the attached PDF notes (topic: $topic). ")
            } else {
                append("on the topic: '$topic'. ")
            }
            append("Difficulty: ${difficulty.label}. ")
            append("${languageMode.promptDirective} ")
            append("Each question must have exactly 4 distinct options, a 0-based correctIndex (0..3), and a clear explanation.")
        }

        val promptContent = content {
            if (pdfBytes != null) {
                inlineData(pdfBytes, "application/pdf")
            }
            text(promptText)
        }

        val jsonString = runWithFallback(primaryQuizModel, fallbackQuizModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val root = JSONObject(jsonString)
        val arr = root.getJSONArray("questions")
        val questions = (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val qText = obj.optString("question").trim()
            val optsArr = obj.optJSONArray("options") ?: return@mapNotNull null
            val opts = (0 until optsArr.length()).map { optsArr.optString(it).trim() }.filter { it.isNotEmpty() }
            if (qText.isBlank() || opts.size < 2) return@mapNotNull null
            val correctIdx = obj.optInt("correctIndex", 0).coerceIn(0, opts.lastIndex)
            val explanation = obj.optString("explanation", "Review the core concept above.").trim()
            McqQuestion(
                question = qText,
                options = opts.take(4),
                correctIndex = correctIdx,
                explanation = explanation
            )
        }
        if (questions.isEmpty()) throw IllegalStateException("No quiz questions were generated.")
        return GeneratedQuiz(
            topic = topic,
            difficulty = difficulty,
            languageMode = languageMode,
            questions = questions
        )
    }

    suspend fun generateImportantQuestions(
        topic: String,
        languageMode: LanguageMode,
        pdfBytes: ByteArray? = null
    ): GeneratedQuestionBank {
        val promptText = buildString {
            append("Generate 6 high-probability exam-important questions with model answers and scoring tips ")
            if (pdfBytes != null) {
                append("from the attached PDF notes (subject: $topic). ")
            } else {
                append("for the subject/topic: '$topic'. ")
            }
            append("Include 2 Short Answer (2 Marks) questions, 2 Long Essay (8 Marks) questions, and 2 Conceptual/Viva questions. ")
            append(languageMode.promptDirective)
        }

        val promptContent = content {
            if (pdfBytes != null) {
                inlineData(pdfBytes, "application/pdf")
            }
            text(promptText)
        }

        val jsonString = runWithFallback(primaryQuestionsModel, fallbackQuestionsModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val root = JSONObject(jsonString)
        val arr = root.getJSONArray("items")
        val items = (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val q = obj.optString("question").trim()
            val a = obj.optString("answer").trim()
            if (q.isBlank() || a.isBlank()) return@mapNotNull null
            ImportantQuestionItem(
                category = obj.optString("category", "Important").trim(),
                marks = obj.optString("marks", "5 Marks").trim(),
                question = q,
                answer = a,
                examTip = obj.optString("examTip", "").trim()
            )
        }
        if (items.isEmpty()) throw IllegalStateException("No important questions were generated.")
        return GeneratedQuestionBank(
            topic = topic,
            languageMode = languageMode,
            items = items
        )
    }

    suspend fun generateStudyPlan(
        subject: String,
        daysCount: Int,
        dailyHours: Double,
        focusAreas: String,
        languageMode: LanguageMode
    ): GeneratedStudyPlan {
        val days = daysCount.coerceIn(1, 30)
        val prompt = buildString {
            append("Create a personalized $days-day student study plan for '$subject' ")
            append("assuming $dailyHours hours per day. ")
            if (focusAreas.isNotBlank()) {
                append("Weak areas / focus topics: $focusAreas. ")
            }
            append("Generate between ${days.coerceAtLeast(3)} and ${(days * 2).coerceAtMost(24)} specific, actionable tasks distributed across Day 1 to Day $days. ")
            append(languageMode.promptDirective)
        }

        val jsonString = runWithFallback(primaryStudyPlanModel, fallbackStudyPlanModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val root = JSONObject(jsonString)
        val overview = root.optString("overview", "Focused study schedule for $subject.").trim()
        val arr = root.getJSONArray("tasks")
        val tasks = (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = obj.optString("title").trim()
            if (title.isBlank()) return@mapNotNull null
            StudyTaskItem(
                dayLabel = obj.optString("dayLabel", "Day ${i + 1}").trim().take(40),
                title = title.take(180),
                durationMinutes = obj.optLong("durationMinutes", 45L).coerceIn(15L, 240L),
                completed = false
            )
        }.take(60)
        if (tasks.isEmpty()) throw IllegalStateException("No study tasks were generated.")
        return GeneratedStudyPlan(
            subject = subject,
            overview = overview,
            tasks = tasks
        )
    }
}
