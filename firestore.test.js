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

test("Unauthenticated users cannot read or write any ClearLedger collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("categories").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("cat_1")
      .set({
        userId: ALICE_UID,
        name: "Groceries",
        monthlyLimitCents: 60000,
        iconKey: "CART",
        colorKey: "EMERALD",
        createdAt: past,
        updatedAt: past,
      })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("transactions").get()
  );
});

test("Owner can create, update, list, and delete budget categories with valid bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("cat_groceries")
      .set({
        userId: ALICE_UID,
        name: "Groceries",
        monthlyLimitCents: 65000,
        iconKey: "CART",
        colorKey: "EMERALD",
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("categories").get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("cat_groceries")
      .update({
        name: "Organic Groceries",
        monthlyLimitCents: 75000,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject ghost field on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("cat_ghost")
      .set({
        id: "cat_ghost",
        userId: ALICE_UID,
        name: "Dining",
        monthlyLimitCents: 30000,
        iconKey: "RESTAURANT",
        colorKey: "AMBER",
        createdAt: past,
        updatedAt: past,
      })
  );

  // Reject negative or zero limit
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("cat_groceries")
      .update({
        monthlyLimitCents: 0,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("cat_groceries")
      .update({
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("cat_groceries")
      .delete()
  );
});

test("Owner can link bank accounts, queue pending payments, and move them to tracked transactions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bankAccounts")
      .doc("bank_chase")
      .set({
        userId: ALICE_UID,
        institutionName: "Chase",
        accountName: "Total Checking",
        accountMask: "4821",
        accountType: "CHECKING",
        sourceType: "STATEMENT",
        lastSyncedAt: past,
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("pendingPayments")
      .doc("pay_1")
      .set({
        userId: ALICE_UID,
        merchant: "Trader Joe's",
        amountCents: 6425,
        paymentDateMillis: Date.now() - 86400000,
        suggestedCategoryId: "cat_groceries",
        bankAccountId: "bank_chase",
        bankAccountLabel: "Chase •••• 4821",
        sourceType: "STATEMENT",
        externalPaymentId: "stmt_fitid_001",
        note: "Weekly grocery run",
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("pendingPayments")
      .doc("pay_1")
      .update({
        suggestedCategoryId: "cat_dining",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("txn_1")
      .set({
        userId: ALICE_UID,
        merchant: "Trader Joe's",
        amountCents: 6425,
        transactionDateMillis: Date.now() - 86400000,
        monthKey: "2026-11",
        categoryId: "cat_groceries",
        bankAccountId: "bank_chase",
        bankAccountLabel: "Chase •••• 4821",
        sourceType: "STATEMENT",
        externalPaymentId: "stmt_fitid_001",
        createdAt: past,
        updatedAt: past,
      })
  );

  // Reject future server timestamp spoofing
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("txn_future")
      .set({
        userId: ALICE_UID,
        merchant: "Future Coffee",
        amountCents: 500,
        transactionDateMillis: Date.now(),
        monthKey: "2026-11",
        categoryId: "cat_groceries",
        bankAccountId: "",
        bankAccountLabel: "Manual Entry",
        sourceType: "MANUAL",
        externalPaymentId: "",
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's financial records", async () => {
  const past = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("alice_txn")
      .set({
        userId: ALICE_UID,
        merchant: "Whole Foods",
        amountCents: 8910,
        transactionDateMillis: Date.now() - 3600000,
        monthKey: "2026-11",
        categoryId: "cat_groceries",
        bankAccountId: "",
        bankAccountLabel: "Manual Entry",
        sourceType: "MANUAL",
        externalPaymentId: "",
        createdAt: past,
        updatedAt: past,
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("transactions").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("alice_txn")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("alice_txn")
      .update({
        merchant: "Hijacked",
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("categories")
      .doc("bob_inject")
      .set({
        userId: BOB_UID,
        name: "Injected",
        monthlyLimitCents: 1000,
        iconKey: "CART",
        colorKey: "EMERALD",
        createdAt: past,
        updatedAt: past,
      })
  );
});
