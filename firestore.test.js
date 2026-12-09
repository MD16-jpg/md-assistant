const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_exec_1";
const BOB_UID = "bob_exec_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated users cannot read or write any MD Assistant collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("profile")
      .doc("context")
      .set({
        userId: ALICE_UID,
        displayName: "Unauthorized",
        businessName: "",
        goals: "",
        preferences: "",
        languageStyle: "AUTO",
        createdAt: now,
        updatedAt: now,
      })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("saved_drafts").get()
  );
});

test("ExecutiveProfile: owner can create/update context; cross-user and ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const profileRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("profile")
    .doc("context");

  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      displayName: "Aarav Mehta",
      businessName: "Kala Loom Apparel",
      goals: "Scale D2C sales across Gujarat and Maharashtra",
      preferences: "Direct bullet points, Gujlish for WhatsApp drafts",
      languageStyle: "AUTO",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    profileRef.update({
      displayName: "Aarav M.",
      languageStyle: "GUJLISH",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / shadow update
  await assertFails(
    profileRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid language enum
  await assertFails(
    profileRef.update({
      languageStyle: "FRENCH",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future timestamp
  await assertFails(
    profileRef.update({
      displayName: "Future",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject cross-user access
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("profile")
      .doc("context")
      .get()
  );
});

test("Conversations & Messages: Kotlin-aligned create, update, pin, query, and parent gate work", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  const convRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_001");

  // Orphan message before conversation exists must fail (Parent Gate)
  await assertFails(
    convRef.collection("messages").doc("msg_orphan").set({
      userId: ALICE_UID,
      conversationId: "conv_001",
      role: "user",
      content: "Orphan message",
      hasImageAttachment: false,
      createdAt: created,
    })
  );

  // Valid conversation creation (no @DocumentId `id` field)
  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "Payment Reminder Email",
      category: "WRITING",
      lastPreview: "Mane client ne payment reminder email lakhi aapo...",
      messageCount: 1,
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject payload containing @DocumentId `id` field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_bad_id")
      .set({
        id: "conv_bad_id",
        userId: ALICE_UID,
        title: "Invalid",
        category: "GENERAL",
        lastPreview: "",
        messageCount: 0,
        pinned: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Valid user and model messages after parent conversation exists
  await assertSucceeds(
    convRef.collection("messages").doc("msg_001").set({
      userId: ALICE_UID,
      conversationId: "conv_001",
      role: "user",
      content: "Mane client ne payment reminder email lakhi aapo, 15 divas late chhe.",
      hasImageAttachment: false,
      createdAt: created,
    })
  );

  await assertSucceeds(
    convRef.collection("messages").doc("msg_002").set({
      userId: ALICE_UID,
      conversationId: "conv_001",
      role: "model",
      content: "Polite but firm tone works best here.",
      hasImageAttachment: false,
      createdAt: new Date(Date.now() - 5000),
    })
  );

  // Messages are immutable (update forbidden)
  await assertFails(
    convRef.collection("messages").doc("msg_001").update({
      content: "Tampered",
    })
  );

  // Partial conversation updates: preview + count, pin toggle, rename
  await assertSucceeds(
    convRef.update({
      lastPreview: "Polite but firm tone works best here.",
      messageCount: 2,
      updatedAt: new Date(Date.now() - 2000),
    })
  );
  await assertSucceeds(
    convRef.update({
      pinned: true,
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    convRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // List queries succeed for owner, fail for another user
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertSucceeds(convRef.collection("messages").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_001")
      .collection("messages")
      .get()
  );
});

test("SavedDrafts: owner CRUD succeeds; cross-user and invalid payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const draftRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("saved_drafts")
    .doc("draft_001");

  await assertSucceeds(
    draftRef.set({
      userId: ALICE_UID,
      title: "Overdue Invoice Follow-Up",
      category: "WRITING",
      content: "Subject: Payment Reminder - Invoice #1042\n\nDear Client...",
      sourceConversationId: "conv_001",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    draftRef.update({
      title: "Overdue Invoice Follow-Up (Final)",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_drafts").get()
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_drafts")
      .doc("draft_001")
      .get()
  );

  await assertSucceeds(draftRef.delete());
});
