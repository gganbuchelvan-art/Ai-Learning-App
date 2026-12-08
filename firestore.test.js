const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: cannot read or write any user profile or learning collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("quizAttempts").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Hacker",
      preferredLanguage: "ENGLISH",
      dailyGoalMinutes: 30,
      totalQuizzes: 0,
      totalXp: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("StudentProfile: owner create, partial update, cross-user denial, and immutable createdAt guard", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Ananya R",
      email: "ananya@college.edu",
      department: "Computer Science",
      yearOfStudy: "3rd Year",
      preferredLanguage: "BILINGUAL",
      dailyGoalMinutes: 60,
      totalQuizzes: 0,
      totalXp: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial profile update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "TAMIL",
      dailyGoalMinutes: 90,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Partial progress increment update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalQuizzes: 1,
      totalXp: 50,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field (Shadow Update)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("ChatMessageEntity, StudyNote, QuizAttempt, QuestionBank & StudyPlan: owner CRUD + validation bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Chat message
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "USER",
      text: "Explain Newton's second law in Tamil",
      subject: "Physics",
      languageMode: "BILINGUAL",
      createdAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chatMessages").get());

  // StudyNote (PDF summary)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studyNotes").doc("note_1").set({
      userId: ALICE_UID,
      title: "Operating Systems Unit 1",
      fileName: "os_unit1.pdf",
      pageCount: 12,
      languageMode: "ENGLISH",
      summary: "Process scheduling and CPU synchronization overview.",
      keyPoints: ["FCFS scheduling", "Round Robin quantum", "Deadlock conditions"],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject StudyNote with @DocumentId `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("studyNotes").doc("note_bad").set({
      id: "note_bad",
      userId: ALICE_UID,
      title: "Bad Note",
      fileName: "bad.pdf",
      pageCount: 1,
      languageMode: "ENGLISH",
      summary: "Test",
      keyPoints: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  // QuizAttempt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("quizAttempts").doc("quiz_1").set({
      userId: ALICE_UID,
      topic: "Data Structures",
      difficulty: "MEDIUM",
      languageMode: "ENGLISH",
      score: 4,
      totalQuestions: 5,
      accuracyPercent: 80,
      createdAt: now,
    })
  );
  // Reject invalid score > totalQuestions
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("quizAttempts").doc("quiz_bad").set({
      userId: ALICE_UID,
      topic: "Data Structures",
      difficulty: "MEDIUM",
      languageMode: "ENGLISH",
      score: 6,
      totalQuestions: 5,
      accuracyPercent: 100,
      createdAt: now,
    })
  );

  // QuestionBank
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("questionBanks").doc("bank_1").set({
      userId: ALICE_UID,
      topic: "DBMS Normalization",
      languageMode: "BILINGUAL",
      content: "Q1: Define 3NF with example.",
      questionCount: 6,
      createdAt: now,
    })
  );

  // StudyPlan create & task toggle update
  const initialTasks = [
    { dayLabel: "Day 1", title: "Review Arrays & Linked Lists", durationMinutes: 60, completed: false },
    { dayLabel: "Day 2", title: "Practice Trees & Graphs", durationMinutes: 60, completed: false },
  ];
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studyPlans").doc("plan_1").set({
      userId: ALICE_UID,
      subject: "Algorithms Exam",
      daysCount: 7,
      dailyHours: 2.0,
      languageMode: "ENGLISH",
      overview: "Focused 7-day revision plan.",
      tasks: initialTasks,
      completedCount: 0,
      totalCount: 2,
      createdAt: now,
      updatedAt: now,
    })
  );

  const updatedTasks = [
    { dayLabel: "Day 1", title: "Review Arrays & Linked Lists", durationMinutes: 60, completed: true },
    { dayLabel: "Day 2", title: "Practice Trees & Graphs", durationMinutes: 60, completed: false },
  ];
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studyPlans").doc("plan_1").update({
      tasks: updatedTasks,
      completedCount: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("studyPlans").doc("plan_1").get());
});
