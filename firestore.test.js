const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_retailer_uid";
const BOB_UID = "bob_retailer_uid";
const DEVICE_ID = "dev_TEST0001";
const POLICY_TOKEN = "tok_AbCdEfGhIjKlMnOpQrStUvWx1234";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function verifiedDb(uid) {
  return testEnv
    .authenticatedContext(uid, { email: `${uid}@example.com`, email_verified: true })
    .firestore();
}

function unverifiedDb(uid) {
  return testEnv
    .authenticatedContext(uid, { email: `${uid}@example.com`, email_verified: false })
    .firestore();
}

function makeDevicePayload(uid, ts) {
  return {
    id: DEVICE_ID,
    ownerId: uid,
    activationKey: "KG-ABCD-1234",
    policyToken: POLICY_TOKEN,
    customerName: "Ramesh Patel",
    customerPhone: "+91 98250 11223",
    deviceBrand: "Samsung",
    deviceModel: "Galaxy A55 5G",
    imei1: "356938035643809",
    imei2: "",
    totalPrice: 32000,
    downPayment: 8000,
    loanAmount: 24000,
    tenureMonths: 8,
    monthlyEmi: 3000,
    paidInstallments: 0,
    remainingAmount: 24000,
    nextDueDate: "2027-01-15",
    policyStatus: "active",
    enrollmentStatus: "pending",
    lockMessage: "Your monthly handset EMI installment is overdue.",
    disableFactoryReset: true,
    disableSafeBoot: true,
    disableUsbTransfer: true,
    disableUninstall: true,
    commandVersion: 1,
    createdAt: ts,
    updatedAt: ts,
  };
}

function makePolicyPayload(uid, ts) {
  return {
    ownerId: uid,
    deviceId: DEVICE_ID,
    activationKey: "KG-ABCD-1234",
    policyStatus: "active",
    lockTitle: "EMI Payment Overdue — Device Locked",
    lockMessage: "Your monthly handset EMI installment is overdue.",
    shopName: "Parth Telecom",
    supportPhone: "+91 98765 43210",
    upiId: "parthtele@upi",
    overdueAmount: 3000,
    nextDueDate: "2027-01-15",
    disableFactoryReset: true,
    disableSafeBoot: true,
    disableUsbTransfer: true,
    disableUninstall: true,
    commandVersion: 1,
    createdAt: ts,
    updatedAt: ts,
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

test("Unauthenticated user: cannot read retailers/devices or list devicePolicies", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("retailers").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("devices").where("ownerId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("devicePolicies").get());
});

test("Retailer profile: verified owner create/update succeeds; cross-user & unverified fail", async () => {
  const now = new Date(Date.now() - 1000);
  const unverified = unverifiedDb(ALICE_UID);
  const aliceDb = verifiedDb(ALICE_UID);
  const bobDb = verifiedDb(BOB_UID);

  const profilePayload = {
    uid: ALICE_UID,
    shopName: "Parth Telecom",
    ownerName: "Pranav Soni",
    supportPhone: "+91 98765 43210",
    upiId: "parthtele@upi",
    dpcPackageName: "com.aistudio.kistguard.dpcxqm",
    dpcApkUrl: "https://github.com/pranavsoni265/KistGaurd/releases/download/latest-dpc/kistguard-dpc.apk",
    dpcChecksumSha256: "abc123",
    defaultLockMessage: "EMI payment overdue. Contact retailer.",
    createdAt: now,
    updatedAt: now,
  };

  await assertFails(unverified.collection("retailers").doc(ALICE_UID).set(profilePayload));
  await assertSucceeds(aliceDb.collection("retailers").doc(ALICE_UID).set(profilePayload));
  await assertSucceeds(
    aliceDb.collection("retailers").doc(ALICE_UID).update({
      shopName: "Parth Mobile Hub",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("retailers").doc(ALICE_UID).get());
});

test("Atomic device + devicePolicy batch create, lock update, payment, and DPC token get", async () => {
  const created = new Date(Date.now() - 10000);
  const aliceDb = verifiedDb(ALICE_UID);
  const bobDb = verifiedDb(BOB_UID);
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("devices").doc(DEVICE_ID), makeDevicePayload(ALICE_UID, created));
  batch.set(aliceDb.collection("devicePolicies").doc(POLICY_TOKEN), makePolicyPayload(ALICE_UID, created));
  batch.set(
    aliceDb.collection("devices").doc(DEVICE_ID).collection("commands").doc("cmd_1"),
    {
      ownerId: ALICE_UID,
      deviceId: DEVICE_ID,
      commandType: "ENROLL_KEY_CREATED",
      message: "Generated Activation Key KG-ABCD-1234.",
      issuedAt: created,
    }
  );
  await assertSucceeds(batch.commit());

  // Customer DPC polls single devicePolicy document by 32-char secret token without auth
  await assertSucceeds(unauthDb.collection("devicePolicies").doc(POLICY_TOKEN).get());

  // Owner filtered query succeeds; unfiltered query and cross-owner query fail
  await assertSucceeds(aliceDb.collection("devices").where("ownerId", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("devices").get());
  await assertFails(bobDb.collection("devices").doc(DEVICE_ID).get());

  // Subcollection filtered queries succeed for owner
  await assertSucceeds(
    aliceDb
      .collection("devices")
      .doc(DEVICE_ID)
      .collection("commands")
      .where("ownerId", "==", ALICE_UID)
      .get()
  );

  // Lock command batch update
  const lockBatch = aliceDb.batch();
  const updatedTs = new Date(Date.now() - 1000);
  lockBatch.update(aliceDb.collection("devices").doc(DEVICE_ID), {
    policyStatus: "locked",
    enrollmentStatus: "enrolled",
    lockMessage: "Overdue EMI lock",
    commandVersion: 2,
    updatedAt: updatedTs,
  });
  lockBatch.update(aliceDb.collection("devicePolicies").doc(POLICY_TOKEN), {
    policyStatus: "locked",
    lockTitle: "EMI Payment Overdue — Device Locked",
    lockMessage: "Overdue EMI lock",
    shopName: "Parth Telecom",
    supportPhone: "+91 98765 43210",
    upiId: "parthtele@upi",
    overdueAmount: 3000,
    nextDueDate: "2027-01-15",
    disableFactoryReset: true,
    disableSafeBoot: true,
    disableUsbTransfer: true,
    disableUninstall: true,
    commandVersion: 2,
    updatedAt: updatedTs,
  });
  await assertSucceeds(lockBatch.commit());
});

test("Device heartbeat: DPC check-in succeeds for valid policyToken, owner can read, cross-user & unknown token fail", async () => {
  const created = new Date(Date.now() - 10000);
  const aliceDb = verifiedDb(ALICE_UID);
  const bobDb = verifiedDb(BOB_UID);
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("devices").doc(DEVICE_ID), makeDevicePayload(ALICE_UID, created));
  batch.set(aliceDb.collection("devicePolicies").doc(POLICY_TOKEN), makePolicyPayload(ALICE_UID, created));
  await assertSucceeds(batch.commit());

  const heartbeatPayload = {
    policyToken: POLICY_TOKEN,
    isDeviceOwner: true,
    isDeviceAdmin: true,
    frpEnabled: true,
    frpAccountCount: 1,
    deviceModel: "Samsung Galaxy A55 5G",
    androidVersion: "Android 14 (API 34)",
    policyStatus: "active",
    commandVersion: 1,
    lastSeenAtMillis: Date.now(),
  };

  // Customer DPC client writes heartbeat using policyToken
  await assertSucceeds(unauthDb.collection("deviceHeartbeats").doc(POLICY_TOKEN).set(heartbeatPayload));

  // Unknown policyToken heartbeat write is denied
  await assertFails(
    unauthDb.collection("deviceHeartbeats").doc("tok_Unknown99999999999999999999").set({
      ...heartbeatPayload,
      policyToken: "tok_Unknown99999999999999999999",
    })
  );

  // Owning retailer reads heartbeat; unauthenticated or other retailer is denied
  await assertSucceeds(aliceDb.collection("deviceHeartbeats").doc(POLICY_TOKEN).get());
  await assertFails(unauthDb.collection("deviceHeartbeats").doc(POLICY_TOKEN).get());
  await assertFails(bobDb.collection("deviceHeartbeats").doc(POLICY_TOKEN).get());
  await assertFails(aliceDb.collection("deviceHeartbeats").get());

  // Cross-user delete fails; owning retailer can batch-delete even pending/locked device records
  await assertFails(bobDb.collection("devices").doc(DEVICE_ID).delete());
  await assertFails(bobDb.collection("devicePolicies").doc(POLICY_TOKEN).delete());
  const delBatch = aliceDb.batch();
  delBatch.delete(aliceDb.collection("deviceHeartbeats").doc(POLICY_TOKEN));
  delBatch.delete(aliceDb.collection("devicePolicies").doc(POLICY_TOKEN));
  delBatch.delete(aliceDb.collection("devices").doc(DEVICE_ID));
  await assertSucceeds(delBatch.commit());
});

