package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class LanguageMode(val label: String, val nativeLabel: String, val promptDirective: String) {
    ENGLISH(
        label = "English",
        nativeLabel = "English",
        promptDirective = "Respond in clear, structured academic English."
    ),
    TAMIL(
        label = "Tamil",
        nativeLabel = "தமிழ்",
        promptDirective = "Respond in clear, natural academic Tamil (தமிழ்) using Tamil script, keeping essential technical keywords in parentheses when helpful."
    ),
    BILINGUAL(
        label = "Bilingual",
        nativeLabel = "EN + தமிழ்",
        promptDirective = "Provide a bilingual academic explanation: first give the clear English explanation, then immediately provide the Tamil (தமிழ்) explanation in Tamil script."
    );

    companion object {
        fun fromRaw(raw: String?): LanguageMode =
            entries.firstOrNull { it.name == raw } ?: BILINGUAL
    }
}

enum class QuizDifficulty(val label: String) {
    EASY("Easy"),
    MEDIUM("Medium"),
    HARD("Hard");

    companion object {
        fun fromRaw(raw: String?): QuizDifficulty =
            entries.firstOrNull { it.name == raw } ?: MEDIUM
    }
}

@Keep
@IgnoreExtraProperties
data class StudentProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val department: String = "",
    val yearOfStudy: String = "",
    val preferredLanguage: String = LanguageMode.BILINGUAL.name,
    val dailyGoalMinutes: Long = 60L,
    val totalQuizzes: Long = 0L,
    val totalXp: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessageEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "USER",
    val text: String = "",
    val subject: String = "General",
    val languageMode: String = LanguageMode.BILINGUAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyNote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val fileName: String = "",
    val pageCount: Long = 0L,
    val languageMode: String = LanguageMode.BILINGUAL.name,
    val summary: String = "",
    val keyPoints: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuizAttempt(
    @DocumentId val id: String = "",
    val userId: String = "",
    val topic: String = "",
    val difficulty: String = QuizDifficulty.MEDIUM.name,
    val languageMode: String = LanguageMode.ENGLISH.name,
    val score: Long = 0L,
    val totalQuestions: Long = 5L,
    val accuracyPercent: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuestionBank(
    @DocumentId val id: String = "",
    val userId: String = "",
    val topic: String = "",
    val languageMode: String = LanguageMode.BILINGUAL.name,
    val content: String = "",
    val questionCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyTaskItem(
    val dayLabel: String = "",
    val title: String = "",
    val durationMinutes: Long = 45L,
    val completed: Boolean = false
) {
    fun toMap(): Map<String, Any> = mapOf(
        "dayLabel" to dayLabel.take(40),
        "title" to title.take(180),
        "durationMinutes" to durationMinutes.coerceIn(5L, 480L),
        "completed" to completed
    )
}

@Keep
@IgnoreExtraProperties
data class StudyPlan(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subject: String = "",
    val daysCount: Long = 7L,
    val dailyHours: Double = 2.0,
    val languageMode: String = LanguageMode.ENGLISH.name,
    val overview: String = "",
    val tasks: List<StudyTaskItem> = emptyList(),
    val completedCount: Long = 0L,
    val totalCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// Transient UI / Gemini Structured Output Models
data class McqQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class GeneratedQuiz(
    val topic: String,
    val difficulty: QuizDifficulty,
    val languageMode: LanguageMode,
    val questions: List<McqQuestion>
)

data class GeneratedPdfSummary(
    val title: String,
    val summary: String,
    val keyPoints: List<String>
)

data class ImportantQuestionItem(
    val category: String,
    val marks: String,
    val question: String,
    val answer: String,
    val examTip: String
)

data class GeneratedQuestionBank(
    val topic: String,
    val languageMode: LanguageMode,
    val items: List<ImportantQuestionItem>
)

data class GeneratedStudyPlan(
    val subject: String,
    val overview: String,
    val tasks: List<StudyTaskItem>
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
