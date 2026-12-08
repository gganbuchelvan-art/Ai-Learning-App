package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.GeneratedQuestionBank
import com.example.model.LanguageMode
import com.example.model.QuestionBank
import com.example.model.StudyPlan
import com.example.model.UiState
import com.example.pdf.LoadedPdfDocument
import com.example.ui.components.EmptyNotesCard
import com.example.ui.components.LanguageModeBar
import com.example.ui.components.TtsSpeakButton
import com.example.ui.theme.SuccessEmerald

@Composable
fun ExamHubScreen(
    questionBanksState: UiState<List<QuestionBank>>,
    latestGeneratedQuestions: GeneratedQuestionBank?,
    studyPlansState: UiState<List<StudyPlan>>,
    loadedPdf: LoadedPdfDocument?,
    isQuestionsGenerating: Boolean,
    isPlanGenerating: Boolean,
    selectedLanguage: LanguageMode,
    activeSpeakId: String?,
    isSpeaking: Boolean,
    onSelectLanguage: (LanguageMode) -> Unit,
    onGenerateQuestions: (String, Boolean) -> Unit,
    onDeleteQuestionBank: (String) -> Unit,
    onGeneratePlan: (String, Int, Double, String) -> Unit,
    onTogglePlanTask: (StudyPlan, Int) -> Unit,
    onDeletePlan: (String) -> Unit,
    onToggleSpeak: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                SegmentedButton(
                    selected = selectedSubTab == 0,
                    onClick = { selectedSubTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text("Important Qs")
                }
                SegmentedButton(
                    selected = selectedSubTab == 1,
                    onClick = { selectedSubTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp)) }
                ) {
                    Text("Study Plans")
                }
            }
        }

        if (selectedSubTab == 0) {
            ImportantQuestionsPane(
                questionBanksState = questionBanksState,
                latestGenerated = latestGeneratedQuestions,
                loadedPdf = loadedPdf,
                isGenerating = isQuestionsGenerating,
                selectedLanguage = selectedLanguage,
                activeSpeakId = activeSpeakId,
                isSpeaking = isSpeaking,
                onSelectLanguage = onSelectLanguage,
                onGenerateQuestions = onGenerateQuestions,
                onDeleteQuestionBank = onDeleteQuestionBank,
                onToggleSpeak = onToggleSpeak
            )
        } else {
            StudyPlansPane(
                studyPlansState = studyPlansState,
                isGenerating = isPlanGenerating,
                selectedLanguage = selectedLanguage,
                onSelectLanguage = onSelectLanguage,
                onGeneratePlan = onGeneratePlan,
                onTogglePlanTask = onTogglePlanTask,
                onDeletePlan = onDeletePlan
            )
        }
    }
}

@Composable
private fun ImportantQuestionsPane(
    questionBanksState: UiState<List<QuestionBank>>,
    latestGenerated: GeneratedQuestionBank?,
    loadedPdf: LoadedPdfDocument?,
    isGenerating: Boolean,
    selectedLanguage: LanguageMode,
    activeSpeakId: String?,
    isSpeaking: Boolean,
    onSelectLanguage: (LanguageMode) -> Unit,
    onGenerateQuestions: (String, Boolean) -> Unit,
    onDeleteQuestionBank: (String) -> Unit,
    onToggleSpeak: (String, String) -> Unit
) {
    var topic by rememberSaveable { mutableStateOf("") }
    var useLoadedPdf by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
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
                    Text(
                        text = "Exam-Important Questions Generator",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Generates 2-Mark short questions, 8-Mark essay questions, and Viva prompts with model answers & scoring tips.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = topic,
                        onValueChange = { topic = it },
                        label = { Text("Subject or Syllabus Topic") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("imp_questions_topic_input"),
                        shape = MaterialTheme.shapes.medium
                    )

                    if (loadedPdf != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Use PDF: ${loadedPdf.fileName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = useLoadedPdf, onCheckedChange = { useLoadedPdf = it })
                        }
                    }

                    LanguageModeBar(selected = selectedLanguage, onSelect = onSelectLanguage)

                    Button(
                        onClick = { onGenerateQuestions(topic, useLoadedPdf) },
                        enabled = !isGenerating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("generate_imp_questions_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Preparing Question Bank...")
                        } else {
                            Text("Generate Important Questions")
                        }
                    }
                }
            }
        }

        if (latestGenerated != null) {
            item {
                Text(
                    text = "Latest Generated (${latestGenerated.topic})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(latestGenerated.items.indices.toList(), key = { "imp_$it" }) { idx ->
                val item = latestGenerated.items[idx]
                val speakId = "imp_latest_$idx"
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${item.category} • ${item.marks}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            TtsSpeakButton(
                                itemId = speakId,
                                textToSpeak = "${item.question}. Answer: ${item.answer}",
                                isSpeakingActive = isSpeaking && activeSpeakId == speakId,
                                onToggleSpeak = onToggleSpeak
                            )
                        }
                        Text(
                            text = item.question,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = item.answer,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (item.examTip.isNotBlank()) {
                            Text(
                                text = "Exam Tip: ${item.examTip}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Saved Question Banks",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        when (questionBanksState) {
            is UiState.Loading -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item { Text(questionBanksState.message, color = MaterialTheme.colorScheme.error) }
            }
            is UiState.Success -> {
                if (questionBanksState.data.isEmpty()) {
                    item {
                        EmptyNotesCard(
                            title = "No Question Banks Yet",
                            subtitle = "Generate exam questions for any topic or PDF and review them offline anytime."
                        )
                    }
                } else {
                    items(questionBanksState.data, key = { it.id.ifBlank { it.hashCode().toString() } }) { bank ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bank.topic,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${bank.questionCount} questions • ${LanguageMode.fromRaw(bank.languageMode).nativeLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    TtsSpeakButton(
                                        itemId = bank.id,
                                        textToSpeak = bank.content,
                                        isSpeakingActive = isSpeaking && activeSpeakId == bank.id,
                                        onToggleSpeak = onToggleSpeak
                                    )
                                    IconButton(onClick = { onDeleteQuestionBank(bank.id) }) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete question bank"
                                        )
                                    }
                                }
                                Text(
                                    text = bank.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyPlansPane(
    studyPlansState: UiState<List<StudyPlan>>,
    isGenerating: Boolean,
    selectedLanguage: LanguageMode,
    onSelectLanguage: (LanguageMode) -> Unit,
    onGeneratePlan: (String, Int, Double, String) -> Unit,
    onTogglePlanTask: (StudyPlan, Int) -> Unit,
    onDeletePlan: (String) -> Unit
) {
    var subject by rememberSaveable { mutableStateOf("") }
    var focusAreas by rememberSaveable { mutableStateOf("") }
    var daysCount by rememberSaveable { mutableIntStateOf(7) }
    var dailyHours by rememberSaveable { mutableStateOf(2.0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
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
                    Text(
                        text = "Personalized AI Study Planner",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it },
                        label = { Text("Target Exam or Subject") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("study_plan_subject_input"),
                        shape = MaterialTheme.shapes.medium
                    )

                    OutlinedTextField(
                        value = focusAreas,
                        onValueChange = { focusAreas = it },
                        label = { Text("Weak Topics or Goals (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium
                    )

                    Text("Duration & Daily Commitment", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 7, 14).forEach { days ->
                            FilterChip(
                                selected = daysCount == days,
                                onClick = { daysCount = days },
                                label = { Text("$days Days") }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1.0, 2.0, 4.0).forEach { hrs ->
                            FilterChip(
                                selected = dailyHours == hrs,
                                onClick = { dailyHours = hrs },
                                label = { Text("${hrs.toInt()} hr/day") }
                            )
                        }
                    }

                    LanguageModeBar(selected = selectedLanguage, onSelect = onSelectLanguage)

                    Button(
                        onClick = { onGeneratePlan(subject, daysCount, dailyHours, focusAreas) },
                        enabled = !isGenerating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("generate_study_plan_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Building Study Plan...")
                        } else {
                            Text("Create Personalized Study Plan")
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Your Study Schedules",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        when (studyPlansState) {
            is UiState.Loading -> {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            is UiState.Error -> {
                item { Text(studyPlansState.message, color = MaterialTheme.colorScheme.error) }
            }
            is UiState.Success -> {
                if (studyPlansState.data.isEmpty()) {
                    item {
                        EmptyNotesCard(
                            title = "No Study Plans Created",
                            subtitle = "Enter your exam subject above and let SmartLearn AI build a day-by-day checklist."
                        )
                    }
                } else {
                    items(studyPlansState.data, key = { it.id.ifBlank { it.hashCode().toString() } }) { plan ->
                        val ratio = if (plan.totalCount > 0) {
                            plan.completedCount.toFloat() / plan.totalCount.toFloat()
                        } else 0f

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
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = plan.subject,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${plan.daysCount} days • ${plan.dailyHours}h/day • ${plan.completedCount}/${plan.totalCount} done",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    IconButton(onClick = { onDeletePlan(plan.id) }) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete study plan"
                                        )
                                    }
                                }

                                Text(
                                    text = plan.overview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                LinearProgressIndicator(
                                    progress = { ratio.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )

                                plan.tasks.forEachIndexed { idx, task ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(MaterialTheme.shapes.small)
                                            .clickable { onTogglePlanTask(plan, idx) }
                                            .padding(vertical = 6.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (task.completed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                            contentDescription = if (task.completed) "Completed" else "Pending",
                                            tint = if (task.completed) SuccessEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${task.dayLabel} — ${task.title}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Text(
                                            text = "${task.durationMinutes}m",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
