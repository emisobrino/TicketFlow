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

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validCreatePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    merchantName: "Ferreteria Central",
    totalAmount: 116.0,
    taxAmount: 16.0,
    subtotalAmount: 100.0,
    currency: "USD",
    category: "TOOLS",
    receiptDate: "2026-11-28",
    monthKey: "2026-11",
    deductible: true,
    source: "AI_SCAN",
    lineItemsSummary: ["Taladro percutor - $60.00", "Juego de llaves - $40.00"],
    projectTag: "Obra Norte",
    notes: "Compra urgente de herramientas",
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot list, read, or write expenses", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("exp_1")
      .set(validCreatePayload(ALICE_UID))
  );
});

test("Authenticated owner: Kotlin create and partial update payloads succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("expenses")
    .doc("exp_1");

  await assertSucceeds(ref.set(validCreatePayload(ALICE_UID)));

  // Partial update omitting immutable fields (createdAt, userId, source)
  await assertSucceeds(
    ref.update({
      merchantName: "Ferreteria Central SA",
      totalAmount: 120.5,
      taxAmount: 16.5,
      subtotalAmount: 104.0,
      category: "TOOLS",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // New categories (RENT, COMMON_EXPENSES, CLOTHING, TECHNOLOGY, CARD_PAYMENT) + recurring + attachment
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_rent").set(
      validCreatePayload(ALICE_UID, {
        category: "RENT",
        recurring: true,
        dueDayOfMonth: 5,
        attachmentUri: "file:///data/user/0/com.example/files/receipts/rent_nov.pdf",
        attachmentMimeType: "application/pdf",
      })
    )
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_rent").update({
      recurring: true,
      dueDayOfMonth: 10,
      attachmentUri: "file:///data/user/0/com.example/files/receipts/rent_nov_v2.jpg",
      attachmentMimeType: "image/jpeg",
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").doc("exp_card").set(
      validCreatePayload(ALICE_UID, { category: "CARD_PAYMENT", recurring: false })
    )
  );

  // List query matching ExpenseRepository.observeExpenses(uid)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("expenses").get()
  );

  // Current month query matching ExpenseRepository.observeCurrentMonthTotals(uid, monthKey)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .where("monthKey", "==", "2026-11")
      .get()
  );
});

test("Rejects @DocumentId id field, ghost fields, future timestamps, and immutable mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const expensesCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("expenses");

  // @DocumentId `id` key in body must fail
  await assertFails(
    expensesCol.doc("exp_with_id").set(validCreatePayload(ALICE_UID, { id: "exp_with_id" }))
  );

  // Ghost field must fail
  await assertFails(
    expensesCol.doc("exp_ghost").set(validCreatePayload(ALICE_UID, { isVerified: true }))
  );

  // Future timestamp must fail
  await assertFails(
    expensesCol
      .doc("exp_future")
      .set(validCreatePayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Negative amount must fail
  await assertFails(
    expensesCol.doc("exp_neg").set(validCreatePayload(ALICE_UID, { totalAmount: -10 }))
  );

  // Invalid category must fail
  await assertFails(
    expensesCol.doc("exp_bad_cat").set(validCreatePayload(ALICE_UID, { category: "GAMING" }))
  );

  // Invalid dueDayOfMonth (0 or 32) must fail
  await assertFails(
    expensesCol.doc("exp_bad_day_0").set(validCreatePayload(ALICE_UID, { recurring: true, dueDayOfMonth: 0 }))
  );
  await assertFails(
    expensesCol.doc("exp_bad_day_32").set(validCreatePayload(ALICE_UID, { recurring: true, dueDayOfMonth: 32 }))
  );

  // Oversized attachmentUri (> 500 chars) must fail
  await assertFails(
    expensesCol
      .doc("exp_big_uri")
      .set(validCreatePayload(ALICE_UID, { attachmentUri: "file:///" + "a".repeat(500) }))
  );

  // Create valid doc, then try mutating immutable createdAt
  await assertSucceeds(expensesCol.doc("exp_imm").set(validCreatePayload(ALICE_UID)));
  await assertFails(
    expensesCol.doc("exp_imm").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Cross-user isolation: Alice cannot read, list, update, or delete Bob's expenses", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("expenses")
      .doc("bob_exp")
      .set(validCreatePayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobExpRef = aliceDb
    .collection("users")
    .doc(BOB_UID)
    .collection("expenses")
    .doc("bob_exp");

  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("expenses").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("expenses")
      .where("monthKey", "==", "2026-11")
      .get()
  );
  await assertFails(bobExpRef.get());
  await assertFails(bobExpRef.update({ merchantName: "Hijacked" }));
  await assertFails(bobExpRef.delete());

  // Also Alice cannot spoof Bob's userId under Alice's path
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("expenses")
      .doc("spoof")
      .set(validCreatePayload(BOB_UID))
  );
});
