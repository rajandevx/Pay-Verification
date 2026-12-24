const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_merchant_1";
const BOB_UID = "bob_merchant_2";
const HASH_64 = "a".repeat(64);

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any PayVerify collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("orders").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("credentials").get());
});

test("Owner can create & update MerchantProfile; cannot spoof merchantId or access other user", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      merchantId: "PV-MER-102458",
      businessName: "ABC Technologies",
      displayName: "ABC Tech",
      upiId: "merchant@okaxis",
      upiDisplayName: "ABC Technologies",
      accountLastFour: "1234",
      accountStatus: "ACTIVE",
      integrationStatus: "NOT_CONNECTED",
      setupCompleted: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Partial update allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      setupCompleted: true,
      integrationStatus: "CONNECTED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable merchantId update denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      merchantId: "PV-MER-999999",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Extra ghost field denied on create
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      merchantId: "PV-MER-222222",
      accountStatus: "ACTIVE",
      integrationStatus: "NOT_CONNECTED",
      setupCompleted: false,
      isAdmin: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Cross-user read denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("orders").get());
});

test("API Credentials store hashed secrets only and allow revocation only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const credRef = aliceDb.collection("users").doc(ALICE_UID).collection("credentials").doc("cred_1");

  await assertSucceeds(
    credRef.set({
      userId: ALICE_UID,
      merchantId: "PV-MER-102458",
      label: "Primary Live Key",
      environment: "LIVE",
      publicKey: "pv_live_abcdefgh123456",
      secretKeyPrefix: "pv_sec_abcd...wxyz",
      secretKeyHash: HASH_64,
      webhookSecretPrefix: "whsec_abcd...wxyz",
      webhookSecretHash: HASH_64,
      deviceTokenPrefix: "pvt_abcd...wxyz",
      deviceTokenHash: HASH_64,
      status: "ACTIVE",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Revocation allowed
  await assertSucceeds(
    credRef.update({
      status: "REVOKED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Re-activating revoked key denied
  await assertFails(
    credRef.update({
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("PaymentOrders lock terminal SUCCESS state and validate bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const orderRef = aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("ord_1");

  await assertSucceeds(
    orderRef.set({
      userId: ALICE_UID,
      orderRef: "PV102401",
      amountInr: 499.0,
      currency: "INR",
      customerNote: "Pro plan",
      upiUri: "upi://pay?pa=merchant@okaxis&pn=ABC&am=499.00&cu=INR&tn=PV102401",
      status: "PENDING",
      verificationSource: "QR_ONLY",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("orders").doc("ord_bad_ts").set({
      userId: ALICE_UID,
      orderRef: "PV102402",
      amountInr: 100.0,
      currency: "INR",
      upiUri: "upi://pay?pa=merchant@okaxis&pn=ABC&am=100.00&cu=INR&tn=PV102402",
      status: "PENDING",
      verificationSource: "QR_ONLY",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Transition to SUCCESS allowed
  await assertSucceeds(
    orderRef.update({
      status: "SUCCESS",
      verificationSource: "GATEWAY_WEBHOOK",
      utrReference: "435912345678",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Mutating terminal SUCCESS order denied
  await assertFails(
    orderRef.update({
      status: "FAILED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(orderRef.delete());

  // Empty/scoped list query succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("orders").get());
});

test("Transactions, Devices, Webhooks & AuditLogs follow strict ownership and append-only guarantees", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").set({
      userId: ALICE_UID,
      amountInr: 250.0,
      currency: "INR",
      txType: "CREDIT",
      status: "UNDER_REVIEW",
      verificationSource: "SMS_SUPPLEMENTARY",
      messageFingerprint: HASH_64,
      bankOrApp: "HDFC Bank",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").delete()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("dev_1").set({
      userId: ALICE_UID,
      deviceName: "Merchant Pixel",
      manufacturer: "Google",
      model: "Pixel 9",
      androidVersion: "15",
      smsPermissionGranted: false,
      notificationAccessGranted: true,
      status: "ACTIVE",
      lastSyncAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  const whRef = aliceDb.collection("users").doc(ALICE_UID).collection("webhooks").doc("wh_1");
  await assertSucceeds(
    whRef.set({
      userId: ALICE_UID,
      eventType: "payment.verified",
      targetUrl: "https://merchant.example/webhook",
      signaturePreview: "t=1700,v1=abcd1234...",
      deliveryStatus: "SIMULATED",
      httpStatusCode: 200,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(whRef.delete());

  const auditRef = aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").doc("aud_1");
  await assertSucceeds(
    auditRef.set({
      userId: ALICE_UID,
      action: "CREDENTIAL_GENERATED",
      resourceType: "API_CREDENTIAL",
      resourceId: "cred_1",
      details: "Generated new live credential pair",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(auditRef.update({ details: "tampered" }));
});
