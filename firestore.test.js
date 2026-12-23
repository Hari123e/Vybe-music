const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "owner_admin_1";
const ALICE_UID = "alice_user_1";
const BOB_UID = "bob_user_2";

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

test("Unauthenticated users are denied all access", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("tracks").where("published", "==", true).get());
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("uploadJobs").get());
  await assertFails(db.collection("auditLogs").get());
});

test("Spoofed admin email without email_verified is denied admin writes", async () => {
  const spoofDb = testEnv
    .authenticatedContext("spoof_uid", {
      email: "h4hareesh123@gmail.com",
      email_verified: false,
    })
    .firestore();
  const now = new Date(Date.now() - 2000);
  await assertFails(
    spoofDb.collection("tracks").doc("trk_1").set({
      title: "Spoofed Track",
      artist: "Attacker",
      genre: "Electronic",
      streamUrl: "https://example.com/audio.mp3",
      published: true,
      uploadedByUid: "spoof_uid",
      playCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Bootstrapped verified admin can manage tracks, albums, uploadJobs, auditLogs", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "h4hareesh123@gmail.com",
      email_verified: true,
    })
    .firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    adminDb.collection("tracks").doc("trk_aurora").set({
      title: "Aurora Signal",
      artist: "VYBE Collective",
      album: "Midnight Frequency",
      genre: "Electronic",
      language: "Instrumental",
      durationMs: 214000,
      codec: "FLAC",
      bitrateKbps: 1411,
      sampleRateHz: 48000,
      bitDepth: 24,
      sourceFormat: "FLAC",
      qualityTier: "LOSSLESS",
      streamUrl: "https://cdn.example.com/aurora.flac",
      artworkUrl: "https://cdn.example.com/aurora.jpg",
      licenseType: "Owner Authorized Master",
      rightsHolder: "VYBE Studio",
      licenseStatus: "VERIFIED",
      published: true,
      featured: true,
      trending: true,
      downloadable: true,
      playCount: 0,
      uploadedByUid: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("uploadJobs").doc("job_1").set({
      fileName: "aurora_master.flac",
      mimeType: "audio/flac",
      sizeBytes: 42000000,
      extractedCodec: "FLAC",
      extractedBitrateKbps: 1411,
      extractedDurationMs: 214000,
      status: "PUBLISHED",
      progressPercent: 100,
      trackId: "trk_aurora",
      createdByUid: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("auditLogs").doc("log_1").set({
      actorUid: ADMIN_UID,
      actorEmail: "h4hareesh123@gmail.com",
      action: "PUBLISH_TRACK",
      targetType: "TRACK",
      targetId: "trk_aurora",
      details: "Published Aurora Signal to catalogue",
      createdAt: now,
    })
  );

  // Audit logs are immutable
  await assertFails(
    adminDb.collection("auditLogs").doc("log_1").update({ action: "TAMPERED" })
  );
  await assertFails(adminDb.collection("auditLogs").doc("log_1").delete());
});

test("Normal user can read published tracks, increment playCount, and cannot read unpublished or mutate metadata", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const admin = ctx.firestore();
    await admin.collection("tracks").doc("pub_1").set({
      title: "Published Track",
      artist: "Artist A",
      genre: "Ambient",
      streamUrl: "https://cdn.example.com/pub1.mp3",
      published: true,
      uploadedByUid: ADMIN_UID,
      playCount: 5,
      createdAt: now,
      updatedAt: now,
    });
    await admin.collection("tracks").doc("draft_1").set({
      title: "Draft Track",
      artist: "Artist B",
      genre: "Ambient",
      streamUrl: "https://cdn.example.com/draft1.mp3",
      published: false,
      uploadedByUid: ADMIN_UID,
      playCount: 0,
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("tracks").where("published", "==", true).get());
  await assertFails(aliceDb.collection("tracks").get());
  await assertFails(aliceDb.collection("tracks").doc("draft_1").get());
  await assertSucceeds(
    aliceDb.collection("tracks").doc("pub_1").update({
      playCount: 6,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("tracks").doc("pub_1").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("tracks").doc("pub_1").update({
      playCount: 999,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("User data isolation across profiles, playlists, likes, history, and downloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      preferredQuality: "HIGH",
      wifiOnlyHiRes: true,
      cacheLimitMb: 1024,
      crossfadeSeconds: 4,
      volumeNormalization: true,
      totalListeningSeconds: 120,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_1").set({
      userId: ALICE_UID,
      title: "Night Drive",
      description: "Neon ambient synths",
      mood: "Late Night",
      trackIds: ["pub_1"],
      sharedPublicly: false,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("playlists").get()
  );
  // Reject @DocumentId `id` injection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("playlists").doc("pl_2").set({
      id: "pl_2",
      userId: ALICE_UID,
      title: "Invalid",
      trackIds: [],
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Copyright claim workflow enforces reporter ownership and admin review", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "h4hareesh123@gmail.com",
      email_verified: true,
    })
    .firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("copyrightClaims").doc("clm_1").set({
      reporterUid: ALICE_UID,
      trackId: "pub_1",
      trackTitle: "Published Track",
      reason: "Unauthorized sample clearance check request.",
      contactEmail: "alice@example.com",
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("copyrightClaims").where("reporterUid", "==", ALICE_UID).get()
  );
  await assertFails(bobDb.collection("copyrightClaims").doc("clm_1").get());
  await assertFails(
    aliceDb.collection("copyrightClaims").doc("clm_1").update({
      status: "RESOLVED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    adminDb.collection("copyrightClaims").doc("clm_1").update({
      status: "UNDER_REVIEW",
      resolutionNote: "Investigating master license.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
