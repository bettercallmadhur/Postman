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
const EVE_UID = "eve_uid_003";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = (msAgo = 5000) => new Date(Date.now() - msAgo);
const futureDate = (msAhead = 60000) => new Date(Date.now() + msAhead);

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

// --- 1. PRIVATE USER ACCOUNT & LINKED DEVICES ---

test("Users: unauthenticated and cross-user PII access are strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      username: "alice_001",
      createdAt: pastDate(10000),
      updatedAt: pastDate(10000),
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));
});

test("Users & Devices: owner create, partial update, immutable guards, and shadow field rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(10000);

  // Mirror PostmanRepository.ensureUserInitialized payload
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice Carter",
      username: "alice_001",
      about: "Connect. Communicate. Everywhere.",
      avatarColor: 2,
      readReceiptsEnabled: true,
      showOnlineStatus: true,
      discoverable: true,
      notificationsEnabled: true,
      blockedUserIds: [],
      publicKeyFingerprint: "AA:BB:CC:DD:EE:FF:00:11",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial profile, photo data URI & phone number update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice C.",
      about: "Building Postman",
      phoneNumber: "+14155550199",
      phoneVerified: true,
      photoUrl: "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/",
      updatedAt: pastDate(1000),
    })
  );

  // Removing profile photo (null) succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      photoUrl: null,
      updatedAt: pastDate(900),
    })
  );

  // Reject oversized phoneNumber (> 24 chars)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      phoneNumber: "+123456789012345678901234567890",
      updatedAt: pastDate(800),
    })
  );

  // Reject ghost/shadow field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      about: "Future",
      updatedAt: futureDate(),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Linked device subcollection: owner create & list succeed, cross-user denied
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("dev_pixel9").set({
      deviceName: "Google Pixel 9",
      platform: "Android",
      publicKeyFingerprint: "AA:BB:CC:DD:EE:FF:00:11",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").get()
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("devices").get()
  );
});

// --- 2. PUBLIC NON-PII DIRECTORY ---

test("Directory: filtered discoverable query succeeds; unfiltered query and cross-user writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  const sampleHash = "a".repeat(64);
  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Carter",
      username: "alice_001",
      about: "Available",
      avatarColor: 1,
      photoUrl: "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/",
      phoneLookupHashes: [sampleHash],
      discoverable: true,
      online: true,
      publicKeyFingerprint: "AA:BB:CC:DD:EE:FF:00:11",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Mirrors PostmanRepository.observeDirectory & username/phone lookup queries
  await assertSucceeds(
    bobDb.collection("directory").where("discoverable", "==", true).get()
  );
  await assertSucceeds(
    bobDb.collection("directory").where("discoverable", "==", true).where("username", "==", "alice_001").get()
  );
  await assertSucceeds(
    bobDb.collection("directory").where("discoverable", "==", true).where("phoneLookupHashes", "array-contains", sampleHash).get()
  );

  // Reject oversized phoneLookupHashes (> 3 entries)
  await assertFails(
    aliceDb.collection("directory").doc(ALICE_UID).update({
      phoneLookupHashes: ["h1", "h2", "h3", "h4"],
      updatedAt: pastDate(1000),
    })
  );

  // Unfiltered directory query must fail
  await assertFails(bobDb.collection("directory").get());

  // Cross-user directory modification must fail
  await assertFails(
    bobDb.collection("directory").doc(ALICE_UID).update({ online: false, updatedAt: pastDate(1000) })
  );
});

// --- 3. CONVERSATIONS & MESSAGES ---

test("Conversations & Messages: member-scoped access, queries, edits, reactions, and non-member isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const created = pastDate(10000);

  // Alice creates a direct conversation with Bob
  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_1").set({
      type: "DIRECT",
      title: "",
      description: "",
      memberUids: [ALICE_UID, BOB_UID],
      adminUids: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      participantColors: { [ALICE_UID]: 1, [BOB_UID]: 2 },
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageType: "TEXT",
      typingUids: [],
      encrypted: true,
      createdBy: ALICE_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Mirrors PostmanRepository.observeConversations
  await assertSucceeds(
    bobDb.collection("conversations").where("memberUids", "array-contains", BOB_UID).get()
  );
  // Unfiltered conversations query fails
  await assertFails(bobDb.collection("conversations").get());
  // Eve cannot read Alice-Bob conversation
  await assertFails(eveDb.collection("conversations").doc("conv_1").get());

  // Alice sends a message (denormalized memberUids)
  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").set({
      conversationId: "conv_1",
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Hello Bob!",
      messageType: "TEXT",
      voiceDurationSec: 0,
      reactions: {},
      readByUids: [ALICE_UID],
      starredByUids: [],
      edited: false,
      deleted: false,
      clientMessageId: "client-uuid-1",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Mirrors PostmanRepository.observeMessages
  await assertSucceeds(
    bobDb.collection("conversations").doc("conv_1").collection("messages")
      .where("memberUids", "array-contains", BOB_UID).get()
  );

  // Bob can react and mark read, but CANNOT edit Alice's text
  await assertSucceeds(
    bobDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").update({
      reactions: { [BOB_UID]: "❤️" },
      readByUids: [ALICE_UID, BOB_UID],
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    bobDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").update({
      text: "Tampered text",
      edited: true,
      updatedAt: pastDate(1000),
    })
  );

  // Alice can edit her own message
  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").update({
      text: "Hello Bob! (edited)",
      edited: true,
      updatedAt: pastDate(500),
    })
  );

  // Alice sends a cloud-synced IMAGE data URI message; Bob reads it in real time
  await assertSucceeds(
    aliceDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_media_ok").set({
      conversationId: "conv_1",
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Sunset view",
      messageType: "IMAGE",
      mediaLabel: "sunset.jpg",
      mediaUri: "data:image/jpeg;base64," + "A".repeat(4096),
      voiceDurationSec: 0,
      reactions: {},
      readByUids: [ALICE_UID],
      starredByUids: [],
      edited: false,
      deleted: false,
      clientMessageId: "client-media-ok",
      createdAt: pastDate(400),
      updatedAt: pastDate(400),
    })
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_media_ok").get()
  );

  // Oversized mediaUri (> 700,000 chars) must be rejected
  await assertFails(
    aliceDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_media_huge").set({
      conversationId: "conv_1",
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "",
      messageType: "DOCUMENT",
      mediaLabel: "huge.pdf",
      mediaUri: "data:application/pdf;base64," + "B".repeat(700050),
      voiceDurationSec: 0,
      reactions: {},
      readByUids: [ALICE_UID],
      starredByUids: [],
      edited: false,
      deleted: false,
      clientMessageId: "client-media-huge",
      createdAt: pastDate(300),
      updatedAt: pastDate(300),
    })
  );

  // Eve cannot read or write messages in conv_1
  await assertFails(
    eveDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_1").get()
  );
  await assertFails(
    eveDb.collection("conversations").doc("conv_1").collection("messages").doc("msg_eve").set({
      conversationId: "conv_1",
      senderId: EVE_UID,
      senderName: "Eve",
      memberUids: [ALICE_UID, BOB_UID, EVE_UID],
      text: "Intrusion",
      messageType: "TEXT",
      voiceDurationSec: 0,
      reactions: {},
      readByUids: [EVE_UID],
      starredByUids: [],
      edited: false,
      deleted: false,
      clientMessageId: "client-eve",
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
});

// --- 4. TEMPORARY STATUS UPDATES ---

test("Statuses: public feed vs private isolation, view tracking, and author-only delete", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);
  const expiresAt = Date.now() + 86400000;

  await assertSucceeds(
    aliceDb.collection("statuses").doc("st_pub").set({
      authorId: ALICE_UID,
      authorName: "Alice",
      authorAvatarColor: 1,
      text: "Evening coffee in Tokyo",
      backgroundPreset: 0,
      audience: "PUBLIC",
      viewerUids: [ALICE_UID],
      reactions: {},
      expiresAtMillis: expiresAt,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("statuses").doc("st_priv").set({
      authorId: ALICE_UID,
      authorName: "Alice",
      authorAvatarColor: 1,
      text: "Private draft note",
      backgroundPreset: 2,
      audience: "PRIVATE",
      viewerUids: [ALICE_UID],
      reactions: {},
      expiresAtMillis: expiresAt,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob can list PUBLIC statuses & record view, but cannot see PRIVATE status or delete PUBLIC status
  await assertSucceeds(bobDb.collection("statuses").where("audience", "==", "PUBLIC").get());
  await assertFails(bobDb.collection("statuses").doc("st_priv").get());
  await assertSucceeds(
    bobDb.collection("statuses").doc("st_pub").update({
      viewerUids: [ALICE_UID, BOB_UID],
      reactions: { [BOB_UID]: "🔥" },
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(bobDb.collection("statuses").doc("st_pub").delete());
  await assertSucceeds(aliceDb.collection("statuses").doc("st_pub").delete());
});

// --- 5. CALL SESSIONS & SERVER-ONLY SIGNALING ---

test("Calls: participant-only read, client create/update strictly denied, terminal delete only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const created = pastDate(10000);

  // Clients must NOT be able to create calls directly (must use startCall Cloud Function)
  await assertFails(
    aliceDb.collection("calls").doc("call_client_forged").set({
      callId: "call_client_forged",
      callerUid: ALICE_UID,
      receiverUid: BOB_UID,
      callerId: ALICE_UID,
      calleeId: BOB_UID,
      callerName: "Alice",
      receiverName: "Bob",
      participantUids: [ALICE_UID, BOB_UID],
      conversationId: "conv_1",
      roomName: "postman_call_forged",
      callType: "VOICE",
      status: "ringing",
      duration: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Seed server-created ringing call via Admin/rules-disabled context
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("calls").doc("call_srv_1").set({
      callId: "call_srv_1",
      callerUid: ALICE_UID,
      receiverUid: BOB_UID,
      callerId: ALICE_UID,
      calleeId: BOB_UID,
      callerName: "Alice",
      receiverName: "Bob",
      participantUids: [ALICE_UID, BOB_UID],
      conversationId: "conv_1",
      roomName: "postman_call_srv_1",
      callType: "VIDEO",
      status: "ringing",
      duration: 0,
      createdAt: created,
      updatedAt: created,
    });
  });

  // Participants can read & query their own calls; Eve cannot
  await assertSucceeds(bobDb.collection("calls").doc("call_srv_1").get());
  await assertSucceeds(
    bobDb.collection("calls").where("participantUids", "array-contains", BOB_UID).get()
  );
  await assertFails(eveDb.collection("calls").doc("call_srv_1").get());
  await assertFails(eveDb.collection("calls").get());

  // Clients cannot directly change call status or protected call fields
  await assertFails(
    bobDb.collection("calls").doc("call_srv_1").update({
      status: "accepted",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    aliceDb.collection("calls").doc("call_srv_1").update({
      status: "ended",
      duration: 999,
      updatedAt: pastDate(1000),
    })
  );

  // Active ringing call cannot be deleted by client
  await assertFails(aliceDb.collection("calls").doc("call_srv_1").delete());

  // Once backend marks call ended, participant can delete history record while Eve still cannot
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("calls").doc("call_srv_1").update({
      status: "ended",
      endedBy: ALICE_UID,
      duration: 38,
      endReason: "completed",
      updatedAt: pastDate(500),
    });
  });

  await assertFails(eveDb.collection("calls").doc("call_srv_1").delete());
  await assertSucceeds(aliceDb.collection("calls").doc("call_srv_1").delete());
});

// --- 6. PROTECTED FCM DEVICE TOKENS ---

test("FCM Tokens: owner-only read/write and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);
  const sampleToken = "fcm_sample_token_" + "x".repeat(40);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("dev_pixel9").set({
      token: sampleToken,
      deviceId: "dev_pixel9",
      platform: "Android",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Owner can read & update token
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcmTokens").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("dev_pixel9").update({
      active: false,
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user read/write/delete must fail
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("fcmTokens").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("dev_pixel9").set({
      token: sampleToken,
      deviceId: "dev_pixel9",
      platform: "Android",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("dev_pixel9").delete()
  );
});

// --- 7. EPHEMERAL PER-CALL E2EE PUBLIC KEY EXCHANGE ---

test("Call E2EE Keys: participant-only key exchange during active call and non-participant denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const created = pastDate(10000);
  const sampleSpki = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE" + "A".repeat(88);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("calls").doc("call_e2ee_1").set({
      callId: "call_e2ee_1",
      callerUid: ALICE_UID,
      receiverUid: BOB_UID,
      callerName: "Alice",
      receiverName: "Bob",
      participantUids: [ALICE_UID, BOB_UID],
      conversationId: "conv_1",
      roomName: "postman_call_e2ee_1",
      callType: "VIDEO",
      status: "ringing",
      duration: 0,
      createdAt: created,
      updatedAt: created,
    });
  });

  // Alice publishes her ephemeral ECDH public key; Bob publishes his after accepting
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(ALICE_UID).set({
      uid: ALICE_UID,
      callId: "call_e2ee_1",
      publicKey: sampleSpki,
      deviceFingerprint: "AA:BB:CC:DD:EE:FF:00:11",
      algorithm: "ECDH-P256-HKDF-SHA256",
      updatedAt: pastDate(2000),
    })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(BOB_UID).set({
      uid: BOB_UID,
      callId: "call_e2ee_1",
      publicKey: sampleSpki,
      deviceFingerprint: "11:22:33:44:55:66:77:88",
      algorithm: "ECDH-P256-HKDF-SHA256",
      updatedAt: pastDate(1500),
    })
  );

  // Participants can read each other's public keys
  await assertSucceeds(
    bobDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(BOB_UID).get()
  );

  // Bob cannot spoof Alice's public key slot
  await assertFails(
    bobDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(ALICE_UID).set({
      uid: ALICE_UID,
      callId: "call_e2ee_1",
      publicKey: sampleSpki,
      deviceFingerprint: "11:22:33:44:55:66:77:88",
      algorithm: "ECDH-P256-HKDF-SHA256",
      updatedAt: pastDate(1000),
    })
  );

  // Non-participant Eve cannot read or write call keys
  await assertFails(
    eveDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(ALICE_UID).get()
  );
  await assertFails(
    eveDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(EVE_UID).set({
      uid: EVE_UID,
      callId: "call_e2ee_1",
      publicKey: sampleSpki,
      deviceFingerprint: "99:88:77:66:55:44:33:22",
      algorithm: "ECDH-P256-HKDF-SHA256",
      updatedAt: pastDate(1000),
    })
  );

  // Key writes are blocked once backend marks the call ended, but participant cleanup delete works
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("calls").doc("call_e2ee_1").update({
      status: "ended",
      endedBy: ALICE_UID,
      duration: 24,
      endReason: "completed",
      updatedAt: pastDate(500),
    });
  });

  await assertFails(
    aliceDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(ALICE_UID).set({
      uid: ALICE_UID,
      callId: "call_e2ee_1",
      publicKey: sampleSpki,
      deviceFingerprint: "AA:BB:CC:DD:EE:FF:00:11",
      algorithm: "ECDH-P256-HKDF-SHA256",
      updatedAt: pastDate(200),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_e2ee_1").collection("e2eeKeys").doc(ALICE_UID).delete()
  );
});
