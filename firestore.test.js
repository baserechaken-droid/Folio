const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validTimetablePayload(ts) {
  return {
    title: "Algorithms Lecture",
    dayOfWeek: 2,
    startMinutes: 540,
    endMinutes: 630,
    location: "Hall 3B",
    category: "TIMETABLE",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validDailyPlanPayload(ts) {
  return {
    confirmed: false,
    focusNote: "Finish lab prep before evening",
    aiSummary: "Anchored around 1 morning class with two clean focus windows.",
    items: [
      {
        id: "item_1",
        title: "Algorithms Problem Set",
        startMinutes: 660,
        endMinutes: 750,
        category: "FOCUS",
        priority: "HIGH",
        completed: false,
        notes: "Review dynamic programming notes first",
      },
    ],
    createdAt: ts,
    updatedAt: ts,
  };
}

function validDeadlinePayload(ts) {
  return {
    title: "Operating Systems Lab 3",
    courseCode: "CS 301",
    category: "ASSIGNMENT",
    dueEpochMillis: Date.now() + 86400000,
    priority: "HIGH",
    completed: false,
    notes: "Submit PDF report before midnight",
    reminderEnabled: true,
    userId: ALICE_UID,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validFolioClassPayload(ts) {
  return {
    courseCode: "CS 301",
    title: "Operating Systems",
    dayOfWeek: 1,
    startMinutes: 540,
    endMinutes: 630,
    room: "B204",
    building: "Engineering",
    instructor: "Dr. Chen",
    sessionType: "LECTURE",
    colorKey: "TERRACOTTA",
    userId: ALICE_UID,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validFocusSessionPayload(ts) {
  return {
    title: "Deep review before lecture",
    courseCode: "CS 301",
    durationMinutes: 25,
    completedAtMillis: Date.now() - 1000,
    userId: ALICE_UID,
    createdAt: ts,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any Folio collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(db.collection(`users/${ALICE_UID}/timetable`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/timetable`).doc("tt_1").set(validTimetablePayload(ts)));
  await assertFails(db.collection(`users/${ALICE_UID}/dailyPlans`).doc("2026-12-22").set(validDailyPlanPayload(ts)));
  await assertFails(db.collection(`users/${ALICE_UID}/classes`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/deadlines`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/focusSessions`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/tasks`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/settings`).doc("main").get());
  await assertFails(db.collection("unknownRootCollection").doc("doc1").get());
});

test("Owner can list and CRUD classes, deadlines, focusSessions, tasks, and tutorMessages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/classes`).doc("cls_1").set(validFolioClassPayload(past)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/classes`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/classes`).get());

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/deadlines`).doc("dl_1").set(validDeadlinePayload(past)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/deadlines`).get());
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/deadlines`).doc("dl_1").update({ completed: true, updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobDb.collection(`users/${ALICE_UID}/deadlines`).doc("dl_1").get());

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/focusSessions`).doc("fs_1").set(validFocusSessionPayload(past)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/focusSessions`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/focusSessions`).get());

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/tasks`).get());
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/tasks`).doc("t_1").set({ title: "Read ch. 4", completed: false }));
  await assertFails(bobDb.collection(`users/${ALICE_UID}/tasks`).get());

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/tutorMessages`).get());
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/tutorMessages`).doc("m_1").set({ text: "Explain paging" }));
  await assertFails(bobDb.collection(`users/${ALICE_UID}/tutorMessages`).get());
});

test("Owner can CRUD timetable and dailyPlans; invalid bounds and cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/timetable`).doc("tt_1").set(validTimetablePayload(past)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/timetable`).orderBy("startMinutes").get());
  await assertFails(aliceDb.collection(`users/${ALICE_UID}/timetable`).doc("tt_bad").set({
    ...validTimetablePayload(past),
    startMinutes: 600,
    endMinutes: 540,
  }));
  await assertFails(bobDb.collection(`users/${ALICE_UID}/timetable`).doc("tt_1").get());

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/dailyPlans`).doc("2026-12-22").set(validDailyPlanPayload(past)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/dailyPlans`).doc("2026-12-22").update({
    confirmed: true,
    items: [],
    updatedAt: now,
  }));
  await assertFails(aliceDb.collection(`users/${ALICE_UID}/dailyPlans`).doc("2026-12-22").update({
    createdAt: now,
    updatedAt: now,
  }));
  await assertFails(bobDb.collection(`users/${ALICE_UID}/dailyPlans`).doc("2026-12-22").get());
});

test("Owner can read/write settings (both main and preferences); invalid bounds fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/settings`).doc("main").set({
    themeId: "EDITORIAL_LIGHT",
    eveningPromptEnabled: true,
    eveningPromptMinutes: 1200,
    defaultReminderMinutes: 15,
    updatedAt: now,
  }));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/settings`).doc("preferences").set({
    morningBriefingEnabled: true,
    morningBriefingHour: 7,
    morningBriefingMinute: 30,
    deadlineRemindersEnabled: true,
    showWeekend: false,
    semesterLabel: "Spring 2027",
    updatedAt: now,
  }));
  await assertFails(aliceDb.collection(`users/${ALICE_UID}/settings`).doc("main").update({
    eveningPromptMinutes: 2000,
    updatedAt: now,
  }));
  await assertFails(bobDb.collection(`users/${ALICE_UID}/settings`).doc("main").get());
});

test("Legacy Captionier list queries still work for owner and block cross-user", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/generations`).get());
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/favorites`).get());
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/presets`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/generations`).get());
});
