package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.LanguageMode
import com.example.model.QuizAttempt
import com.example.model.QuizDifficulty
import com.example.model.UiState
import com.example.pdf.LoadedPdfDocument
import com.example.ui.components.LanguageModeBar
import com.example.ui.components.QuizAccuracyChart
import com.example.ui.components.TtsSpeakButton
import com.example.ui.theme.SuccessEmerald
import com.example.viewmodel.QuizSessionState

@Composable
fun QuizScreen(
    quizSession: QuizSessionState,
    attemptsState: UiState<List<QuizAttempt>>,
    loadedPdf: LoadedPdfDocument?,
    isGenerating: Boolean,
    selectedLanguage: LanguageMode,
    activeSpeakId: String?,
    isSpeaking: Boolean,
    onSelectLanguage: (LanguageMode) -> Unit,
    onGenerateQuiz: (String, Int, QuizDifficulty, Boolean) -> Unit,
    onSelectAnswer: (Int, Int) -> Unit,
    onSubmitQuiz: () -> Unit,
    onResetQuiz: () -> Unit,
    onToggleSpeak: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var topicInput by rememberSaveable { mutableStateOf("") }
    var questionCount by rememberSaveable { mutableIntStateOf(5) }
    var difficulty by rememberSaveable { mutableStateOf(QuizDifficulty.MEDIUM) }
    var useLoadedPdf by rememberSaveable { mutableStateOf(false) }

    val attempts = (attemptsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (quizSession.quiz == null) {
            // Quiz Generator Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Quiz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Automatic MCQ Quiz Lab",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        OutlinedTextField(
                            value = topicInput,
                            onValueChange = { topicInput = it },
                            label = { Text("Topic or Chapter (e.g., Operating Systems, Calculus)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quiz_topic_input"),
                            shape = MaterialTheme.shapes.medium
                        )

                        if (loadedPdf != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Use uploaded PDF: ${loadedPdf.fileName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = useLoadedPdf,
                                    onCheckedChange = { useLoadedPdf = it }
                                )
                            }
                        }

                        LanguageModeBar(selected = selectedLanguage, onSelect = onSelectLanguage)

                        Text(
                            text = "Questions & Difficulty",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 8, 10).forEach { count ->
                                FilterChip(
                                    selected = questionCount == count,
                                    onClick = { questionCount = count },
                                    label = { Text("$count Qs") }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuizDifficulty.entries.forEach { diff ->
                                FilterChip(
                                    selected = difficulty == diff,
                                    onClick = { difficulty = diff },
                                    label = { Text(diff.label) }
                                )
                            }
                        }

                        Button(
                            onClick = { onGenerateQuiz(topicInput, questionCount, difficulty, useLoadedPdf) },
                            enabled = !isGenerating,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("generate_quiz_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Generating Quiz...")
                            } else {
                                Text("Generate MCQ Quiz")
                            }
                        }
                    }
                }
            }

            // Progress Trend & History
            item {
                QuizAccuracyChart(attempts = attempts)
            }

            if (attempts.isNotEmpty()) {
                item {
                    Text(
                        text = "Recent Quiz Attempts",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                items(attempts, key = { it.id.ifBlank { it.hashCode().toString() } }) { attempt ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = attempt.topic,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${QuizDifficulty.fromRaw(attempt.difficulty).label} • ${LanguageMode.fromRaw(attempt.languageMode).nativeLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                color = if (attempt.accuracyPercent >= 70) {
                                    SuccessEmerald.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                },
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = "${attempt.score}/${attempt.totalQuestions} (${attempt.accuracyPercent}%)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (attempt.accuracyPercent >= 70) SuccessEmerald else MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Active Quiz Session
            val quiz = quizSession.quiz
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = quiz.topic,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${quiz.questions.size} MCQs • ${quiz.difficulty.label} • ${quiz.languageMode.nativeLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        OutlinedButton(onClick = onResetQuiz) {
                            Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Exit")
                        }
                    }
                }
            }

            if (quizSession.isSubmitted && quizSession.lastSavedScore != null) {
                val score = quizSession.lastSavedScore
                val pct = ((score.toDouble() / quiz.questions.size.toDouble()) * 100.0).toInt()
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Quiz Complete! Score: $score / ${quiz.questions.size} ($pct%)",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Earned +${score * 15 + 10} XP and saved to your progress tracker.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            items(quiz.questions.indices.toList(), key = { "q_$it" }) { qIndex ->
                val question = quiz.questions[qIndex]
                val chosen = quizSession.selectedAnswers[qIndex]
                val speakId = "quiz_q_$qIndex"

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "Q${qIndex + 1}. ${question.question}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TtsSpeakButton(
                                itemId = speakId,
                                textToSpeak = "${question.question}. ${question.options.joinToString(". ")}",
                                isSpeakingActive = isSpeaking && activeSpeakId == speakId,
                                onToggleSpeak = onToggleSpeak
                            )
                        }

                        question.options.forEachIndexed { optIdx, optText ->
                            val isChosen = chosen == optIdx
                            val isCorrect = optIdx == question.correctIndex
                            val borderColor = when {
                                quizSession.isSubmitted && isCorrect -> SuccessEmerald
                                quizSession.isSubmitted && isChosen && !isCorrect -> MaterialTheme.colorScheme.error
                                isChosen -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.outline
                            }
                            val containerColor = when {
                                quizSession.isSubmitted && isCorrect -> SuccessEmerald.copy(alpha = 0.12f)
                                quizSession.isSubmitted && isChosen && !isCorrect -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                isChosen -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                else -> MaterialTheme.colorScheme.surface
                            }

                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = containerColor,
                                border = BorderStroke(if (isChosen || (quizSession.isSubmitted && isCorrect)) 1.5.dp else 1.dp, borderColor),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !quizSession.isSubmitted) {
                                        onSelectAnswer(qIndex, optIdx)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${('A' + optIdx)}. ",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = borderColor
                                    )
                                    Text(
                                        text = optText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (quizSession.isSubmitted && isCorrect) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Correct option",
                                            tint = SuccessEmerald,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else if (quizSession.isSubmitted && isChosen && !isCorrect) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Wrong selection",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (quizSession.isSubmitted) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Explanation: ${question.explanation}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                if (!quizSession.isSubmitted) {
                    Button(
                        onClick = onSubmitQuiz,
                        enabled = quizSession.selectedAnswers.size == quiz.questions.size,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("submit_quiz_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(
                            if (quizSession.selectedAnswers.size == quiz.questions.size) {
                                "Submit Quiz & Save Score"
                            } else {
                                "Answer all ${quiz.questions.size} questions (${quizSession.selectedAnswers.size}/${quiz.questions.size})"
                            }
                        )
                    }
                } else {
                    Button(
                        onClick = onResetQuiz,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text("Create Another Quiz")
                    }
                }
            }
        }
    }
}
