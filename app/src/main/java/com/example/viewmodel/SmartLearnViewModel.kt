package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.SmartLearnAiRepository
import com.example.data.SmartLearnRepository
import com.example.model.ChatMessageEntity
import com.example.model.GeneratedQuestionBank
import com.example.model.GeneratedQuiz
import com.example.model.LanguageMode
import com.example.model.QuestionBank
import com.example.model.QuizAttempt
import com.example.model.QuizDifficulty
import com.example.model.StudentProfile
import com.example.model.StudyNote
import com.example.model.StudyPlan
import com.example.model.UiState
import com.example.pdf.LoadedPdfDocument
import com.example.pdf.PdfHelper
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "SmartLearnVM"
private const val STOP_TIMEOUT_MS = 5000L

data class QuizSessionState(
    val quiz: GeneratedQuiz? = null,
    val selectedAnswers: Map<Int, Int> = emptyMap(),
    val isSubmitted: Boolean = false,
    val lastSavedScore: Int? = null
)

class SmartLearnViewModel(
    private val repository: SmartLearnRepository,
    private val aiRepository: SmartLearnAiRepository,
    private val currentUserId: String,
    private val defaultDisplayName: String,
    private val defaultEmail: String?
) : ViewModel() {

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $label", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val profileState: StateFlow<UiState<StudentProfile?>> =
        repository.observeProfile(currentUserId).toUiState("profile")

    val chatMessagesState: StateFlow<UiState<List<ChatMessageEntity>>> =
        repository.observeChatMessages(currentUserId).toUiState("chat history")

    val studyNotesState: StateFlow<UiState<List<StudyNote>>> =
        repository.observeStudyNotes(currentUserId).toUiState("PDF notes")

    val quizAttemptsState: StateFlow<UiState<List<QuizAttempt>>> =
        repository.observeQuizAttempts(currentUserId).toUiState("quiz progress")

    val questionBanksState: StateFlow<UiState<List<QuestionBank>>> =
        repository.observeQuestionBanks(currentUserId).toUiState("question banks")

    val studyPlansState: StateFlow<UiState<List<StudyPlan>>> =
        repository.observeStudyPlans(currentUserId).toUiState("study plans")

    // Active Language Mode & Transient AI States
    private val _selectedLanguage = MutableStateFlow(LanguageMode.BILINGUAL)
    val selectedLanguage: StateFlow<LanguageMode> = _selectedLanguage.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _isChatGenerating = MutableStateFlow(false)
    val isChatGenerating: StateFlow<Boolean> = _isChatGenerating.asStateFlow()

    private val _loadedPdf = MutableStateFlow<LoadedPdfDocument?>(null)
    val loadedPdf: StateFlow<LoadedPdfDocument?> = _loadedPdf.asStateFlow()

    private val _isPdfProcessing = MutableStateFlow(false)
    val isPdfProcessing: StateFlow<Boolean> = _isPdfProcessing.asStateFlow()

    private val _isQuizGenerating = MutableStateFlow(false)
    val isQuizGenerating: StateFlow<Boolean> = _isQuizGenerating.asStateFlow()

    private val _quizSession = MutableStateFlow(QuizSessionState())
    val quizSession: StateFlow<QuizSessionState> = _quizSession.asStateFlow()

    private val _isQuestionsGenerating = MutableStateFlow(false)
    val isQuestionsGenerating: StateFlow<Boolean> = _isQuestionsGenerating.asStateFlow()

    private val _latestGeneratedQuestions = MutableStateFlow<GeneratedQuestionBank?>(null)
    val latestGeneratedQuestions: StateFlow<GeneratedQuestionBank?> = _latestGeneratedQuestions.asStateFlow()

    private val _isPlanGenerating = MutableStateFlow(false)
    val isPlanGenerating: StateFlow<Boolean> = _isPlanGenerating.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureProfileExists(defaultDisplayName, defaultEmail)
        }
    }

    fun setLanguageMode(mode: LanguageMode) {
        _selectedLanguage.value = mode
    }

    fun clearMessages() {
        _bannerMessage.value = null
        _errorMessage.value = null
    }

    fun saveStudentProfile(
        displayName: String,
        department: String,
        yearOfStudy: String,
        preferredLanguage: LanguageMode,
        dailyGoalMinutes: Long
    ) {
        viewModelScope.launch {
            _selectedLanguage.value = preferredLanguage
            val result = repository.saveOrUpdateProfile(
                displayName = displayName,
                email = defaultEmail,
                department = department,
                yearOfStudy = yearOfStudy,
                preferredLanguage = preferredLanguage,
                dailyGoalMinutes = dailyGoalMinutes
            )
            result.onSuccess {
                _bannerMessage.value = "Student profile updated."
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Failed to update profile."
            }
        }
    }

    fun sendChatMessage(question: String, subject: String) {
        val cleanQuestion = question.trim()
        if (cleanQuestion.isEmpty() || _isChatGenerating.value) return
        val language = _selectedLanguage.value

        viewModelScope.launch {
            _isChatGenerating.value = true
            _errorMessage.value = null
            _streamingReply.value = ""
            try {
                val existingHistory = (chatMessagesState.value as? UiState.Success)?.data.orEmpty()
                repository.saveChatMessage("USER", cleanQuestion, subject, language)

                val reply = aiRepository.streamChatReply(
                    historyMessages = existingHistory,
                    userQuestion = cleanQuestion,
                    subject = subject,
                    languageMode = language,
                    onChunk = { partial -> _streamingReply.value = partial }
                )

                if (reply.isNotBlank()) {
                    repository.saveChatMessage("MODEL", reply, subject, language)
                } else {
                    _errorMessage.value = "AI Tutor returned an empty response."
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _errorMessage.value = "AI Tutor timed out. Please try a shorter question or retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat generation failed", e)
                _errorMessage.value = e.localizedMessage ?: "Unable to reach AI Tutor right now."
            } finally {
                _streamingReply.value = null
                _isChatGenerating.value = false
            }
        }
    }

    fun translateChatMessage(message: ChatMessageEntity, targetLanguage: LanguageMode) {
        if (_isChatGenerating.value) return
        viewModelScope.launch {
            _isChatGenerating.value = true
            _errorMessage.value = null
            _streamingReply.value = ""
            try {
                val translated = aiRepository.explainTextInLanguage(message.text, targetLanguage)
                if (translated.isNotBlank()) {
                    repository.saveChatMessage(
                        role = "MODEL",
                        text = translated,
                        subject = message.subject,
                        languageMode = targetLanguage
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _errorMessage.value = "Translation timed out. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Translation failed", e)
                _errorMessage.value = e.localizedMessage ?: "Failed to translate explanation."
            } finally {
                _streamingReply.value = null
                _isChatGenerating.value = false
            }
        }
    }

    fun clearChatHistory() {
        val current = (chatMessagesState.value as? UiState.Success)?.data.orEmpty()
        if (current.isEmpty()) return
        viewModelScope.launch {
            repository.clearChatHistory(current.map { it.id })
                .onSuccess { _bannerMessage.value = "Chat history cleared." }
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Could not clear chat." }
        }
    }

    fun loadPdf(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isPdfProcessing.value = true
            _errorMessage.value = null
            val result = PdfHelper.loadPdfFromUri(context, uri)
            result.onSuccess { doc ->
                _loadedPdf.value = doc
                _bannerMessage.value = "Loaded ${doc.fileName} (${doc.pageCount} pages)."
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Could not read PDF file."
            }
            _isPdfProcessing.value = false
        }
    }

    fun summarizeLoadedPdf() {
        val doc = _loadedPdf.value ?: return
        if (_isPdfProcessing.value) return
        val language = _selectedLanguage.value

        viewModelScope.launch {
            _isPdfProcessing.value = true
            _errorMessage.value = null
            try {
                val summary = aiRepository.summarizePdf(
                    pdfBytes = doc.bytes,
                    fileName = doc.fileName,
                    languageMode = language
                )
                repository.saveStudyNote(
                    title = summary.title,
                    fileName = doc.fileName,
                    pageCount = doc.pageCount,
                    languageMode = language,
                    summary = summary.summary,
                    keyPoints = summary.keyPoints
                ).onSuccess {
                    _bannerMessage.value = "Saved summary for ${summary.title}."
                }.onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Failed to save PDF summary."
                }
            } catch (e: TimeoutCancellationException) {
                _errorMessage.value = "PDF analysis timed out. Try a smaller PDF or retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "PDF summarization failed", e)
                _errorMessage.value = e.localizedMessage ?: "Failed to summarize PDF."
            } finally {
                _isPdfProcessing.value = false
            }
        }
    }

    fun deleteStudyNote(noteId: String) {
        viewModelScope.launch {
            repository.deleteStudyNote(noteId)
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Failed to delete note." }
        }
    }

    fun generateQuiz(
        topic: String,
        questionCount: Int,
        difficulty: QuizDifficulty,
        useLoadedPdf: Boolean
    ) {
        val pdfBytes = if (useLoadedPdf) _loadedPdf.value?.bytes else null
        val effectiveTopic = if (useLoadedPdf && _loadedPdf.value != null) {
            topic.ifBlank { _loadedPdf.value!!.fileName.removeSuffix(".pdf") }
        } else {
            topic.trim()
        }
        if (effectiveTopic.isBlank() && pdfBytes == null) {
            _errorMessage.value = "Please enter a topic or upload a PDF first."
            return
        }
        if (_isQuizGenerating.value) return
        val language = _selectedLanguage.value

        viewModelScope.launch {
            _isQuizGenerating.value = true
            _errorMessage.value = null
            try {
                val quiz = aiRepository.generateMcqQuiz(
                    topic = effectiveTopic.ifBlank { "Uploaded PDF Notes" },
                    questionCount = questionCount,
                    difficulty = difficulty,
                    languageMode = language,
                    pdfBytes = pdfBytes
                )
                _quizSession.value = QuizSessionState(quiz = quiz)
            } catch (e: TimeoutCancellationException) {
                _errorMessage.value = "Quiz generation timed out. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quiz generation failed", e)
                _errorMessage.value = e.localizedMessage ?: "Failed to generate quiz."
            } finally {
                _isQuizGenerating.value = false
            }
        }
    }

    fun selectQuizAnswer(questionIndex: Int, optionIndex: Int) {
        val current = _quizSession.value
        if (current.isSubmitted) return
        _quizSession.value = current.copy(
            selectedAnswers = current.selectedAnswers + (questionIndex to optionIndex)
        )
    }

    fun submitQuiz() {
        val session = _quizSession.value
        val quiz = session.quiz ?: return
        if (session.isSubmitted) return

        val score = quiz.questions.indices.count { idx ->
            session.selectedAnswers[idx] == quiz.questions[idx].correctIndex
        }
        _quizSession.value = session.copy(
            isSubmitted = true,
            lastSavedScore = score
        )

        viewModelScope.launch {
            repository.recordQuizAttempt(
                topic = quiz.topic,
                difficulty = quiz.difficulty,
                languageMode = quiz.languageMode,
                score = score,
                totalQuestions = quiz.questions.size
            ).onSuccess {
                _bannerMessage.value = "Quiz saved: $score/${quiz.questions.size} (+${score * 15 + 10} XP)"
            }.onFailure { err ->
                _errorMessage.value = err.localizedMessage ?: "Score calculated, but failed to save to cloud."
            }
        }
    }

    fun resetQuizSession() {
        _quizSession.value = QuizSessionState()
    }

    fun generateImportantQuestions(topic: String, useLoadedPdf: Boolean) {
        val pdfBytes = if (useLoadedPdf) _loadedPdf.value?.bytes else null
        val effectiveTopic = if (useLoadedPdf && _loadedPdf.value != null) {
            topic.ifBlank { _loadedPdf.value!!.fileName.removeSuffix(".pdf") }
        } else {
            topic.trim()
        }
        if (effectiveTopic.isBlank() && pdfBytes == null) {
            _errorMessage.value = "Please enter a subject/topic or load a PDF."
            return
        }
        if (_isQuestionsGenerating.value) return
        val language = _selectedLanguage.value

        viewModelScope.launch {
            _isQuestionsGenerating.value = true
            _errorMessage.value = null
            try {
                val generated = aiRepository.generateImportantQuestions(
                    topic = effectiveTopic.ifBlank { "PDF Exam Notes" },
                    languageMode = language,
                    pdfBytes = pdfBytes
                )
                _latestGeneratedQuestions.value = generated

                val formattedContent = buildString {
                    generated.items.forEachIndexed { idx, item ->
                        appendLine("${idx + 1}. [${item.category} • ${item.marks}] ${item.question}")
                        appendLine("Answer: ${item.answer}")
                        if (item.examTip.isNotBlank()) {
                            appendLine("Exam Tip: ${item.examTip}")
                        }
                        appendLine()
                    }
                }.trim()

                repository.saveQuestionBank(
                    topic = generated.topic,
                    languageMode = language,
                    content = formattedContent,
                    questionCount = generated.items.size
                ).onSuccess {
                    _bannerMessage.value = "Generated & saved ${generated.items.size} important questions."
                }
            } catch (e: TimeoutCancellationException) {
                _errorMessage.value = "Important question generation timed out. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Important question generation failed", e)
                _errorMessage.value = e.localizedMessage ?: "Failed to generate important questions."
            } finally {
                _isQuestionsGenerating.value = false
            }
        }
    }

    fun deleteQuestionBank(bankId: String) {
        viewModelScope.launch {
            repository.deleteQuestionBank(bankId)
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Failed to delete question bank." }
        }
    }

    fun generateStudyPlan(
        subject: String,
        daysCount: Int,
        dailyHours: Double,
        focusAreas: String
    ) {
        val cleanSubject = subject.trim()
        if (cleanSubject.isBlank()) {
            _errorMessage.value = "Please enter a subject or exam name."
            return
        }
        if (_isPlanGenerating.value) return
        val language = _selectedLanguage.value

        viewModelScope.launch {
            _isPlanGenerating.value = true
            _errorMessage.value = null
            try {
                val generated = aiRepository.generateStudyPlan(
                    subject = cleanSubject,
                    daysCount = daysCount,
                    dailyHours = dailyHours,
                    focusAreas = focusAreas.trim(),
                    languageMode = language
                )
                repository.saveStudyPlan(
                    subject = generated.subject,
                    daysCount = daysCount,
                    dailyHours = dailyHours,
                    languageMode = language,
                    overview = generated.overview,
                    tasks = generated.tasks
                ).onSuccess {
                    _bannerMessage.value = "Created ${daysCount}-day study plan for $cleanSubject."
                }.onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Failed to save study plan."
                }
            } catch (e: TimeoutCancellationException) {
                _errorMessage.value = "Study plan generation timed out. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Study plan generation failed", e)
                _errorMessage.value = e.localizedMessage ?: "Failed to generate study plan."
            } finally {
                _isPlanGenerating.value = false
            }
        }
    }

    fun toggleStudyTask(plan: StudyPlan, taskIndex: Int) {
        viewModelScope.launch {
            repository.toggleStudyPlanTask(plan, taskIndex)
                .onFailure { err ->
                    _errorMessage.value = err.localizedMessage ?: "Failed to update task."
                }
        }
    }

    fun deleteStudyPlan(planId: String) {
        viewModelScope.launch {
            repository.deleteStudyPlan(planId)
                .onFailure { _errorMessage.value = it.localizedMessage ?: "Failed to delete study plan." }
        }
    }
}
