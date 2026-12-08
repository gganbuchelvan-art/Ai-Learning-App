package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.SmartLearnAiRepository
import com.example.auth.signOut
import com.example.data.SmartLearnRepository
import com.example.data.ThemePreferencesRepository
import com.example.firebase.configureAppCheck
import com.example.model.QuizDifficulty
import com.example.model.UiState
import com.example.tts.SmartLearnTtsManager
import com.example.ui.components.FeedbackBanner
import com.example.ui.screens.AiTutorScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExamHubScreen
import com.example.ui.screens.PdfNotesScreen
import com.example.ui.screens.ProfileSettingsDialog
import com.example.ui.screens.QuizScreen
import com.example.ui.theme.SmartLearnTheme
import com.example.ui.theme.ThemePreference
import com.example.viewmodel.SmartLearnViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private data class NavDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val DESTINATIONS = listOf(
    NavDestination("Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    NavDestination("AI Tutor", Icons.AutoMirrored.Filled.Chat, Icons.AutoMirrored.Outlined.Chat, "nav_tutor"),
    NavDestination("PDFs", Icons.Filled.PictureAsPdf, Icons.Outlined.PictureAsPdf, "nav_pdf"),
    NavDestination("Quiz", Icons.Filled.Quiz, Icons.Outlined.Quiz, "nav_quiz"),
    NavDestination("Exam Hub", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, "nav_exam_hub")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val themeRepo = remember(context) { ThemePreferencesRepository(context.applicationContext) }
            val themePreference by themeRepo.themePreference.collectAsStateWithLifecycle(
                initialValue = ThemePreference.SYSTEM
            )

            SmartLearnTheme(themePreference = themePreference) {
                AppContent(
                    themePreference = themePreference,
                    onSelectTheme = { next ->
                        scope.launch { themeRepo.setThemePreference(next) }
                    },
                    onCycleTheme = {
                        val next = when (themePreference) {
                            ThemePreference.SYSTEM -> ThemePreference.DARK
                            ThemePreference.DARK -> ThemePreference.LIGHT
                            ThemePreference.LIGHT -> ThemePreference.SYSTEM
                        }
                        scope.launch { themeRepo.setThemePreference(next) }
                    }
                )
            }
        }
    }
}

@Composable
private fun AppContent(
    themePreference: ThemePreference,
    onSelectTheme: (ThemePreference) -> Unit,
    onCycleTheme: () -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            themePreference = themePreference,
            onCycleTheme = onCycleTheme,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        val displayName = user.displayName ?: "Student"
        val email = user.email
        key(uid) {
            SmartLearnMainScaffold(
                currentUserId = uid,
                defaultDisplayName = displayName,
                defaultEmail = email,
                themePreference = themePreference,
                onSelectTheme = onSelectTheme,
                onCycleTheme = onCycleTheme
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartLearnMainScaffold(
    currentUserId: String,
    defaultDisplayName: String,
    defaultEmail: String?,
    themePreference: ThemePreference,
    onSelectTheme: (ThemePreference) -> Unit,
    onCycleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: SmartLearnViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                SmartLearnViewModel(
                    repository = SmartLearnRepository(db),
                    aiRepository = SmartLearnAiRepository(),
                    currentUserId = currentUserId,
                    defaultDisplayName = defaultDisplayName,
                    defaultEmail = defaultEmail
                )
            }
        }
    )

    val ttsManager = remember(context) { SmartLearnTtsManager(context.applicationContext) }
    DisposableEffect(ttsManager) {
        onDispose { ttsManager.shutdown() }
    }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val chatState by viewModel.chatMessagesState.collectAsStateWithLifecycle()
    val notesState by viewModel.studyNotesState.collectAsStateWithLifecycle()
    val quizAttemptsState by viewModel.quizAttemptsState.collectAsStateWithLifecycle()
    val questionBanksState by viewModel.questionBanksState.collectAsStateWithLifecycle()
    val studyPlansState by viewModel.studyPlansState.collectAsStateWithLifecycle()

    val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isChatGenerating by viewModel.isChatGenerating.collectAsStateWithLifecycle()
    val loadedPdf by viewModel.loadedPdf.collectAsStateWithLifecycle()
    val isPdfProcessing by viewModel.isPdfProcessing.collectAsStateWithLifecycle()
    val isQuizGenerating by viewModel.isQuizGenerating.collectAsStateWithLifecycle()
    val quizSession by viewModel.quizSession.collectAsStateWithLifecycle()
    val isQuestionsGenerating by viewModel.isQuestionsGenerating.collectAsStateWithLifecycle()
    val latestGeneratedQuestions by viewModel.latestGeneratedQuestions.collectAsStateWithLifecycle()
    val isPlanGenerating by viewModel.isPlanGenerating.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val isSpeaking by ttsManager.isSpeaking.collectAsStateWithLifecycle()
    val activeSpeakId by ttsManager.activeSpeakId.collectAsStateWithLifecycle()
    val ttsStatus by ttsManager.statusMessage.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showProfileDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "SmartLearn AI",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = DESTINATIONS[selectedTab].label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onCycleTheme,
                            modifier = Modifier.testTag("top_theme_toggle")
                        ) {
                            Icon(
                                imageVector = if (themePreference == ThemePreference.DARK) {
                                    Icons.Default.LightMode
                                } else {
                                    Icons.Default.DarkMode
                                },
                                contentDescription = "Toggle light or dark theme"
                            )
                        }
                        IconButton(
                            onClick = { showProfileDialog = true },
                            modifier = Modifier.testTag("top_profile_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = "Student profile and settings"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar {
                        DESTINATIONS.forEachIndexed { index, dest ->
                            val selected = selectedTab == index
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        DESTINATIONS.forEachIndexed { index, dest ->
                            val selected = selectedTab == index
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedTab = index },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 920.dp)
                    ) {
                        val activeFeedback = errorMessage ?: ttsStatus ?: bannerMessage
                        val isErrorFeedback = errorMessage != null
                        if (activeFeedback != null) {
                            FeedbackBanner(
                                message = activeFeedback,
                                isError = isErrorFeedback,
                                onDismiss = {
                                    viewModel.clearMessages()
                                    ttsManager.clearStatus()
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            when (selectedTab) {
                                0 -> DashboardScreen(
                                    profileState = profileState,
                                    notesState = notesState,
                                    quizAttemptsState = quizAttemptsState,
                                    studyPlansState = studyPlansState,
                                    onNavigateTab = { tab -> selectedTab = tab },
                                    onTogglePlanTask = viewModel::toggleStudyTask,
                                    onOpenProfile = { showProfileDialog = true }
                                )

                                1 -> AiTutorScreen(
                                    chatState = chatState,
                                    selectedLanguage = selectedLanguage,
                                    streamingReply = streamingReply,
                                    isGenerating = isChatGenerating,
                                    activeSpeakId = activeSpeakId,
                                    isSpeaking = isSpeaking,
                                    onSelectLanguage = viewModel::setLanguageMode,
                                    onSendMessage = viewModel::sendChatMessage,
                                    onTranslateMessage = viewModel::translateChatMessage,
                                    onClearChat = viewModel::clearChatHistory,
                                    onToggleSpeak = ttsManager::speakOrStop
                                )

                                2 -> PdfNotesScreen(
                                    notesState = notesState,
                                    loadedPdf = loadedPdf,
                                    isPdfProcessing = isPdfProcessing,
                                    selectedLanguage = selectedLanguage,
                                    activeSpeakId = activeSpeakId,
                                    isSpeaking = isSpeaking,
                                    onSelectLanguage = viewModel::setLanguageMode,
                                    onPdfPicked = viewModel::loadPdf,
                                    onSummarizePdf = viewModel::summarizeLoadedPdf,
                                    onQuizFromPdf = {
                                        viewModel.generateQuiz(
                                            topic = loadedPdf?.fileName?.removeSuffix(".pdf") ?: "PDF Notes",
                                            questionCount = 5,
                                            difficulty = QuizDifficulty.MEDIUM,
                                            useLoadedPdf = true
                                        )
                                        selectedTab = 3
                                    },
                                    onQuestionsFromPdf = {
                                        viewModel.generateImportantQuestions(
                                            topic = loadedPdf?.fileName?.removeSuffix(".pdf") ?: "PDF Notes",
                                            useLoadedPdf = true
                                        )
                                        selectedTab = 4
                                    },
                                    onDeleteNote = viewModel::deleteStudyNote,
                                    onToggleSpeak = ttsManager::speakOrStop
                                )

                                3 -> QuizScreen(
                                    quizSession = quizSession,
                                    attemptsState = quizAttemptsState,
                                    loadedPdf = loadedPdf,
                                    isGenerating = isQuizGenerating,
                                    selectedLanguage = selectedLanguage,
                                    activeSpeakId = activeSpeakId,
                                    isSpeaking = isSpeaking,
                                    onSelectLanguage = viewModel::setLanguageMode,
                                    onGenerateQuiz = viewModel::generateQuiz,
                                    onSelectAnswer = viewModel::selectQuizAnswer,
                                    onSubmitQuiz = viewModel::submitQuiz,
                                    onResetQuiz = viewModel::resetQuizSession,
                                    onToggleSpeak = ttsManager::speakOrStop
                                )

                                4 -> ExamHubScreen(
                                    questionBanksState = questionBanksState,
                                    latestGeneratedQuestions = latestGeneratedQuestions,
                                    studyPlansState = studyPlansState,
                                    loadedPdf = loadedPdf,
                                    isQuestionsGenerating = isQuestionsGenerating,
                                    isPlanGenerating = isPlanGenerating,
                                    selectedLanguage = selectedLanguage,
                                    activeSpeakId = activeSpeakId,
                                    isSpeaking = isSpeaking,
                                    onSelectLanguage = viewModel::setLanguageMode,
                                    onGenerateQuestions = viewModel::generateImportantQuestions,
                                    onDeleteQuestionBank = viewModel::deleteQuestionBank,
                                    onGeneratePlan = viewModel::generateStudyPlan,
                                    onTogglePlanTask = viewModel::toggleStudyTask,
                                    onDeletePlan = viewModel::deleteStudyPlan,
                                    onToggleSpeak = ttsManager::speakOrStop
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProfileDialog) {
        val currentProfile = (profileState as? UiState.Success)?.data
        ProfileSettingsDialog(
            profile = currentProfile,
            themePreference = themePreference,
            onSelectTheme = onSelectTheme,
            onSaveProfile = viewModel::saveStudentProfile,
            onSignOut = {
                showProfileDialog = false
                ttsManager.stop()
                signOut(credentialManager = credentialManager, scope = scope)
            },
            onDismiss = { showProfileDialog = false }
        )
    }
}
