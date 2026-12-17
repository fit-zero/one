const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const ALICE_EMAIL = "alice@streamvault.test";
const BOB_UID = "bob_uid_456";
const BOB_EMAIL = "bob@streamvault.test";
const EVE_UID = "eve_uid_789";
const EVE_EMAIL = "eve@streamvault.test";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validVideoPayload(overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    ownerId: ALICE_UID,
    ownerEmail: ALICE_EMAIL,
    ownerName: "Alice",
    title: "Cinema Demo Reel",
    originalExtension: "mkv",
    mimeType: "video/x-matroska",
    durationMs: 42000,
    originalSizeBytes: 18432000,
    sourceType: "LOCAL_VAULT",
    transcodeStatus: "COMPLETED",
    variants: {
      "360p": { status: "READY", width: 640, height: 360, sizeBytes: 3200000, bitrateKbps: 800 },
      "480p": { status: "READY", width: 854, height: 480, sizeBytes: 5100000, bitrateKbps: 1400 },
      "720p": { status: "READY", width: 1280, height: 720, sizeBytes: 9400000, bitrateKbps: 2500 },
      "1080p": { status: "READY", width: 1920, height: 1080, sizeBytes: 16200000, bitrateKbps: 5000 },
    },
    accessMode: "PRIVATE",
    allowedEmails: [],
    shareCode: "SV9A8B7C",
    passwordProtected: false,
    linkRevoked: false,
    allowDownload: false,
    viewCount: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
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

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("videos").where("ownerId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("videos").where("accessMode", "==", "PUBLIC").where("linkRevoked", "==", false).get());
  await assertFails(unauthDb.collection("videos").doc("vid_1").set(validVideoPayload()));
  await assertFails(unauthDb.collection("shareLinks").doc("SV9A8B7C").get());
});

test("Video-only enforcement & schema validation on create", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  await assertSucceeds(aliceDb.collection("videos").doc("vid_1").set(validVideoPayload()));
  await assertFails(aliceDb.collection("videos").doc("vid_pdf").set(validVideoPayload({ mimeType: "application/pdf", originalExtension: "pdf" })));
  await assertFails(aliceDb.collection("videos").doc("vid_ghost").set(validVideoPayload({ id: "vid_ghost", isAdmin: true })));
  await assertFails(aliceDb.collection("videos").doc("vid_future").set(validVideoPayload({ createdAt: new Date(Date.now() + 60000) })));
});

test("4-tier visibility: PRIVATE, RESTRICTED, UNLISTED, PUBLIC & expiry", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("videos").doc("vid_private").set(validVideoPayload());
    await db.collection("videos").doc("vid_restricted").set(
      validVideoPayload({ accessMode: "RESTRICTED", allowedEmails: [BOB_EMAIL], shareCode: "SVRESTRICT" })
    );
    await db.collection("videos").doc("vid_unlisted").set(
      validVideoPayload({ accessMode: "UNLISTED", shareCode: "SVUNLIST", expiresAt: new Date(Date.now() + 3600000) })
    );
    await db.collection("videos").doc("vid_public").set(
      validVideoPayload({ accessMode: "PUBLIC", shareCode: "SVPUBLIC" })
    );
    await db.collection("videos").doc("vid_expired").set(
      validVideoPayload({ accessMode: "UNLISTED", shareCode: "SVEXPIRED", expiresAt: new Date(Date.now() - 60000) })
    );
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const spoofedBobDb = testEnv.authenticatedContext(EVE_UID, { email: BOB_EMAIL, email_verified: false }).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID, { email: EVE_EMAIL, email_verified: true }).firestore();

  await assertFails(bobDb.collection("videos").doc("vid_private").get());
  await assertSucceeds(bobDb.collection("videos").doc("vid_restricted").get());
  await assertFails(spoofedBobDb.collection("videos").doc("vid_restricted").get());
  await assertFails(eveDb.collection("videos").doc("vid_restricted").get());

  // UNLISTED can be fetched by doc ID if link known, but CANNOT be listed in public feed!
  await assertSucceeds(eveDb.collection("videos").doc("vid_unlisted").get());
  await assertFails(eveDb.collection("videos").where("accessMode", "==", "UNLISTED").where("linkRevoked", "==", false).get());

  // PUBLIC can be both fetched and listed in Public Explore feed
  await assertSucceeds(eveDb.collection("videos").doc("vid_public").get());
  await assertSucceeds(eveDb.collection("videos").where("accessMode", "==", "PUBLIC").where("linkRevoked", "==", false).get());

  // Expired link MUST be denied
  await assertFails(eveDb.collection("videos").doc("vid_expired").get());
});

test("WorkManager variant updates, viewCount ABR logging, and query isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();

  await assertSucceeds(aliceDb.collection("videos").doc("vid_wm").set(validVideoPayload({ accessMode: "PUBLIC", transcodeStatus: "PROCESSING" })));
  await assertSucceeds(aliceDb.collection("videos").doc("vid_wm").update({
    transcodeStatus: "COMPLETED",
    variants: {
      "360p": { status: "READY", width: 640, height: 360, sizeBytes: 1200, bitrateKbps: 800 },
      "480p": { status: "READY", width: 854, height: 480, sizeBytes: 2200, bitrateKbps: 1400 },
      "720p": { status: "READY", width: 1280, height: 720, sizeBytes: 4200, bitrateKbps: 2500 },
      "1080p": { status: "READY", width: 1920, height: 1080, sizeBytes: 8200, bitrateKbps: 5000 },
    },
    updatedAt: new Date(Date.now() - 500),
  }));

  await assertSucceeds(bobDb.collection("videos").doc("vid_wm").update({
    viewCount: 1,
    updatedAt: new Date(Date.now() - 300),
  }));

  await assertSucceeds(
    bobDb.collection("videos").doc("vid_wm").collection("accessLogs").doc("log_abr").set({
      videoId: "vid_wm",
      ownerId: ALICE_UID,
      viewerUid: BOB_UID,
      viewerEmail: BOB_EMAIL,
      action: "STREAM",
      resolutionPlayed: "AUTO_ABR",
      createdAt: new Date(Date.now() - 200),
    })
  );

  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_wm").update({
      allowDownload: true,
      updatedAt: new Date(Date.now() - 150),
    })
  );

  await assertFails(
    bobDb.collection("videos").doc("vid_wm").update({
      allowDownload: false,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  await assertSucceeds(
    bobDb.collection("videos").doc("vid_wm").collection("accessLogs").doc("log_dl").set({
      videoId: "vid_wm",
      ownerId: ALICE_UID,
      viewerUid: BOB_UID,
      viewerEmail: BOB_EMAIL,
      action: "DOWNLOAD",
      resolutionPlayed: "720p",
      createdAt: new Date(Date.now() - 100),
    })
  );

  await assertSucceeds(aliceDb.collection("videos").where("ownerId", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("videos").get());
  await assertFails(aliceDb.collection("shareLinks").get());
});
