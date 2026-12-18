const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProject(userId, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId,
    name: "Demo Compose App",
    owner: "octocat",
    repoName: "demo-compose",
    repoUrl: "https://github.com/octocat/demo-compose",
    branch: "main",
    sourceType: "REPO",
    projectStack: "COMPOSE",
    rootSubdir: "",
    privateRepo: false,
    signingConfigured: false,
    sizeBytes: 102400,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validBuild(userId, projectId, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId,
    projectId,
    projectName: "Demo Compose App",
    repoFullName: "octocat/demo-compose",
    branch: "main",
    variant: "DEBUG",
    signedRelease: false,
    workflowStatus: "DISPATCHED",
    currentPhase: "BUILD_STARTED",
    durationSeconds: 0,
    artifactCount: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated user is denied access to projects, builds, and preferences", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection(`users/${ALICE_UID}/projects`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/projects`).doc("proj_1").set(validProject(ALICE_UID)));
  await assertFails(db.collection(`users/${ALICE_UID}/builds`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/preferences`).doc("settings").get());
});

test("Owner can CRUD projects with Kotlin-aligned payload and cannot inject secrets or id", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = db.collection(`users/${ALICE_UID}/projects`).doc("proj_1");

  await assertSucceeds(ref.set(validProject(ALICE_UID)));
  await assertSucceeds(db.collection(`users/${ALICE_UID}/projects`).get());

  await assertSucceeds(
    ref.update({
      signingConfigured: true,
      lastBuildId: "build_1",
      lastBuildStatus: "DISPATCHED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost secret field / @DocumentId id field
  await assertFails(
    db.collection(`users/${ALICE_UID}/projects`).doc("proj_bad").set(
      validProject(ALICE_UID, { githubToken: "ghp_secret" })
    )
  );
  await assertFails(
    db.collection(`users/${ALICE_UID}/projects`).doc("proj_id").set(
      validProject(ALICE_UID, { id: "proj_id" })
    )
  );
  // Reject non-HTTPS repoUrl
  await assertFails(
    db.collection(`users/${ALICE_UID}/projects`).doc("proj_http").set(
      validProject(ALICE_UID, { repoUrl: "http://github.com/octocat/demo" })
    )
  );
  // Reject future timestamp
  await assertFails(
    db.collection(`users/${ALICE_UID}/projects`).doc("proj_future").set(
      validProject(ALICE_UID, { updatedAt: new Date(Date.now() + 60000) })
    )
  );
  // Reject cross-user immutable createdAt tamper
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Build creation verifies parent project existence and supports partial status updates", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projRef = db.collection(`users/${ALICE_UID}/projects`).doc("proj_1");
  const buildRef = db.collection(`users/${ALICE_UID}/builds`).doc("build_1");

  // Fails without parent project
  await assertFails(buildRef.set(validBuild(ALICE_UID, "proj_1")));

  await assertSucceeds(projRef.set(validProject(ALICE_UID)));
  await assertSucceeds(buildRef.set(validBuild(ALICE_UID, "proj_1")));

  await assertSucceeds(
    buildRef.update({
      workflowRunId: 987654321,
      workflowStatus: "SUCCESS",
      conclusion: "success",
      currentPhase: "APK_GENERATED",
      durationSeconds: 142,
      artifactCount: 1,
      htmlUrl: "https://github.com/octocat/demo-compose/actions/runs/987654321",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cannot reassign build projectId
  await assertFails(
    buildRef.update({
      projectId: "proj_other",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user access is strictly blocked", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection(`users/${BOB_UID}/projects`).doc("bob_proj").set(validProject(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection(`users/${BOB_UID}/projects`).get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/projects`).doc("bob_proj").get());
  await assertFails(
    aliceDb.collection(`users/${BOB_UID}/projects`).doc("bob_proj").update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Preferences document restricted to settings ID and valid enums", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const settingsRef = aliceDb.collection(`users/${ALICE_UID}/preferences`).doc("settings");

  await assertSucceeds(
    settingsRef.set({
      userId: ALICE_UID,
      languageCode: "ar",
      themeMode: "DARK",
      notificationsEnabled: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    settingsRef.update({
      languageCode: "en",
      themeMode: "SYSTEM",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/preferences`).doc("other").set({
      userId: ALICE_UID,
      languageCode: "ar",
      themeMode: "DARK",
      notificationsEnabled: false,
      createdAt: now,
      updatedAt: now,
    })
  );
});
