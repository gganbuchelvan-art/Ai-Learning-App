package com.example.data

import android.util.Log
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.ChatMessageEntity
import com.example.model.LanguageMode
import com.example.model.QuestionBank
import com.example.model.QuizAttempt
import com.example.model.QuizDifficulty
import com.example.model.StudentProfile
import com.example.model.StudyNote
import com.example.model.StudyPlan
import com.example.model.StudyTaskItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val TAG = "SmartLearnRepo"

class SmartLearnRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.handleSnapshotErrors(uid: String, path: String, op: OperationType): Flow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, op, path)
            }
            throw error
        }

    fun observeProfile(userId: String): Flow<StudentProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            StudentProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .handleSnapshotErrors(userId, path, OperationType.GET)
        )
    }

    fun observeChatMessages(userId: String): Flow<List<ChatMessageEntity>> = flow {
        val path = "users/$userId/chatMessages"
        emitAll(
            db.collection("users").document(userId).collection("chatMessages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessageEntity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(userId, path, OperationType.LIST)
        )
    }

    fun observeStudyNotes(userId: String): Flow<List<StudyNote>> = flow {
        val path = "users/$userId/studyNotes"
        emitAll(
            db.collection("users").document(userId).collection("studyNotes")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StudyNote::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(userId, path, OperationType.LIST)
        )
    }

    fun observeQuizAttempts(userId: String): Flow<List<QuizAttempt>> = flow {
        val path = "users/$userId/quizAttempts"
        emitAll(
            db.collection("users").document(userId).collection("quizAttempts")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        QuizAttempt::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(userId, path, OperationType.LIST)
        )
    }

    fun observeQuestionBanks(userId: String): Flow<List<QuestionBank>> = flow {
        val path = "users/$userId/questionBanks"
        emitAll(
            db.collection("users").document(userId).collection("questionBanks")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(40)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        QuestionBank::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(userId, path, OperationType.LIST)
        )
    }

    fun observeStudyPlans(userId: String): Flow<List<StudyPlan>> = flow {
        val path = "users/$userId/studyPlans"
        emitAll(
            db.collection("users").document(userId).collection("studyPlans")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        StudyPlan::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(userId, path, OperationType.LIST)
        )
    }

    suspend fun saveOrUpdateProfile(
        displayName: String,
        email: String?,
        department: String,
        yearOfStudy: String,
        preferredLanguage: LanguageMode,
        dailyGoalMinutes: Long
    ): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().ifBlank { "Student" }.take(60)
            val cleanDept = department.trim().take(80)
            val cleanYear = yearOfStudy.trim().take(40)
            val clampedGoal = dailyGoalMinutes.coerceIn(10L, 600L)

            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existingSnap = docRef.get().await()

            if (!existingSnap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "department" to cleanDept,
                    "yearOfStudy" to cleanYear,
                    "preferredLanguage" to preferredLanguage.name,
                    "dailyGoalMinutes" to clampedGoal,
                    "totalQuizzes" to 0L,
                    "totalXp" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val cleanEmail = email?.trim()?.take(120)
                if (!cleanEmail.isNullOrBlank()) {
                    payload["email"] = cleanEmail
                }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to cleanName,
                    "department" to cleanDept,
                    "yearOfStudy" to cleanYear,
                    "preferredLanguage" to preferredLanguage.name,
                    "dailyGoalMinutes" to clampedGoal,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val cleanEmail = email?.trim()?.take(120)
                if (!cleanEmail.isNullOrBlank()) {
                    updates["email"] = cleanEmail
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun ensureProfileExists(defaultName: String, email: String?): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to defaultName.trim().ifBlank { "Student" }.take(60),
                    "department" to "General Studies",
                    "yearOfStudy" to "Undergraduate",
                    "preferredLanguage" to LanguageMode.BILINGUAL.name,
                    "dailyGoalMinutes" to 45L,
                    "totalQuizzes" to 0L,
                    "totalXp" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val cleanEmail = email?.trim()?.take(120)
                if (!cleanEmail.isNullOrBlank()) {
                    payload["email"] = cleanEmail
                }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveChatMessage(
        role: String,
        text: String,
        subject: String,
        languageMode: LanguageMode
    ): Result<Unit> {
        var docPath = "users/unknown/chatMessages"
        return try {
            val uid = requireUserId()
            val cleanText = text.trim().take(15000)
            require(cleanText.isNotEmpty()) { "Message cannot be blank" }
            val docRef = db.collection("users").document(uid).collection("chatMessages").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "role" to if (role == "USER") "USER" else "MODEL",
                "text" to cleanText,
                "subject" to subject.trim().take(80),
                "languageMode" to languageMode.name,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearChatHistory(messageIds: List<String>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid/chatMessages"
        return try {
            val chunks = messageIds.chunked(400)
            for (chunk in chunks) {
                val batch = db.batch()
                for (id in chunk) {
                    if (id.isNotBlank()) {
                        batch.delete(
                            db.collection("users").document(uid).collection("chatMessages").document(id)
                        )
                    }
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveStudyNote(
        title: String,
        fileName: String,
        pageCount: Int,
        languageMode: LanguageMode,
        summary: String,
        keyPoints: List<String>
    ): Result<Unit> {
        var docPath = "users/unknown/studyNotes"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().ifBlank { "PDF Summary" }.take(120)
            val cleanFileName = fileName.trim().ifBlank { "document.pdf" }.take(160)
            val cleanSummary = summary.trim().take(20000)
            require(cleanSummary.isNotEmpty()) { "Summary cannot be empty" }
            val boundedPoints = keyPoints.map { it.trim().take(300) }.filter { it.isNotEmpty() }.take(20)

            val docRef = db.collection("users").document(uid).collection("studyNotes").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to cleanTitle,
                "fileName" to cleanFileName,
                "pageCount" to pageCount.coerceIn(0, 5000).toLong(),
                "languageMode" to languageMode.name,
                "summary" to cleanSummary,
                "keyPoints" to boundedPoints,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyNote(noteId: String): Result<Unit> {
        var docPath = "users/unknown/studyNotes/$noteId"
        return try {
            val uid = requireUserId()
            require(noteId.isNotBlank()) { "Note ID cannot be blank" }
            val docRef = db.collection("users").document(uid).collection("studyNotes").document(noteId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordQuizAttempt(
        topic: String,
        difficulty: QuizDifficulty,
        languageMode: LanguageMode,
        score: Int,
        totalQuestions: Int
    ): Result<Unit> {
        var docPath = "users/unknown/quizAttempts"
        return try {
            val uid = requireUserId()
            val safeTotal = totalQuestions.coerceIn(1, 100)
            val safeScore = score.coerceIn(0, safeTotal)
            val accuracy = ((safeScore.toDouble() / safeTotal.toDouble()) * 100.0).toInt().coerceIn(0, 100)
            val xpEarned = (safeScore * 15L) + 10L

            val attemptRef = db.collection("users").document(uid).collection("quizAttempts").document()
            val userRef = db.collection("users").document(uid)
            docPath = attemptRef.path

            val batch = db.batch()
            batch.set(
                attemptRef,
                mapOf(
                    "userId" to uid,
                    "topic" to topic.trim().ifBlank { "General Quiz" }.take(120),
                    "difficulty" to difficulty.name,
                    "languageMode" to languageMode.name,
                    "score" to safeScore.toLong(),
                    "totalQuestions" to safeTotal.toLong(),
                    "accuracyPercent" to accuracy.toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "totalQuizzes" to FieldValue.increment(1L),
                    "totalXp" to FieldValue.increment(xpEarned),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to record quiz attempt", e)
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveQuestionBank(
        topic: String,
        languageMode: LanguageMode,
        content: String,
        questionCount: Int
    ): Result<Unit> {
        var docPath = "users/unknown/questionBanks"
        return try {
            val uid = requireUserId()
            val cleanContent = content.trim().take(25000)
            require(cleanContent.isNotEmpty()) { "Question content cannot be empty" }
            val docRef = db.collection("users").document(uid).collection("questionBanks").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "topic" to topic.trim().ifBlank { "Important Questions" }.take(120),
                    "languageMode" to languageMode.name,
                    "content" to cleanContent,
                    "questionCount" to questionCount.coerceIn(1, 50).toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteQuestionBank(bankId: String): Result<Unit> {
        var docPath = "users/unknown/questionBanks/$bankId"
        return try {
            val uid = requireUserId()
            require(bankId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("questionBanks").document(bankId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveStudyPlan(
        subject: String,
        daysCount: Int,
        dailyHours: Double,
        languageMode: LanguageMode,
        overview: String,
        tasks: List<StudyTaskItem>
    ): Result<Unit> {
        var docPath = "users/unknown/studyPlans"
        return try {
            val uid = requireUserId()
            val boundedTasks = tasks.take(60)
            require(boundedTasks.isNotEmpty()) { "Study plan must contain at least one task" }
            val docRef = db.collection("users").document(uid).collection("studyPlans").document()
            docPath = docRef.path
            val completedCount = boundedTasks.count { it.completed }.toLong()
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "subject" to subject.trim().ifBlank { "Study Plan" }.take(120),
                    "daysCount" to daysCount.coerceIn(1, 90).toLong(),
                    "dailyHours" to dailyHours.coerceIn(0.5, 16.0),
                    "languageMode" to languageMode.name,
                    "overview" to overview.trim().ifBlank { "Personalized study schedule." }.take(2000),
                    "tasks" to boundedTasks.map { it.toMap() },
                    "completedCount" to completedCount,
                    "totalCount" to boundedTasks.size.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleStudyPlanTask(plan: StudyPlan, taskIndex: Int): Result<Unit> {
        var docPath = "users/unknown/studyPlans/${plan.id}"
        return try {
            val uid = requireUserId()
            require(plan.id.isNotBlank())
            if (taskIndex !in plan.tasks.indices) {
                return Result.failure(IndexOutOfBoundsException("Invalid task index"))
            }
            val updatedTasks = plan.tasks.mapIndexed { idx, item ->
                if (idx == taskIndex) item.copy(completed = !item.completed) else item
            }
            val completedCount = updatedTasks.count { it.completed }.toLong()
            val docRef = db.collection("users").document(uid).collection("studyPlans").document(plan.id)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "tasks" to updatedTasks.map { it.toMap() },
                    "completedCount" to completedCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyPlan(planId: String): Result<Unit> {
        var docPath = "users/unknown/studyPlans/$planId"
        return try {
            val uid = requireUserId()
            require(planId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("studyPlans").document(planId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
