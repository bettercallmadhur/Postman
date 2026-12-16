import { test } from "node:test";
import assert from "node:assert/strict";
import {
  computeDurationSeconds,
  extractBearerToken,
  isRingingExpired,
  validateStartCallInput,
} from "../dist/callHelpers.js";
import {
  createScopedLiveKitToken,
  normalizeLiveKitClientUrl,
} from "../dist/livekit.js";

test("extractBearerToken parses Authorization header properly", () => {
  assert.equal(extractBearerToken("Bearer abc.def.ghi"), "abc.def.ghi");
  assert.equal(extractBearerToken("bearer token123"), "token123");
  assert.equal(extractBearerToken("Basic xyz"), null);
  assert.equal(extractBearerToken(undefined), null);
});

test("createScopedLiveKitToken generates valid room-scoped JWT", async () => {
  const jwt = await createScopedLiveKitToken({
    apiKey: "devkey",
    apiSecret: "secret_0123456789abcdef0123456789abcdef",
    identity: "uid_alice",
    name: "Alice",
    roomName: "postman_call_xyz",
    ttlSeconds: 900,
  });

  const parts = jwt.split(".");
  assert.equal(parts.length, 3);
  const payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
  assert.equal(payload.sub, "uid_alice");
  assert.equal(payload.video.room, "postman_call_xyz");
  assert.equal(payload.video.roomJoin, true);
});

test("normalizeLiveKitClientUrl and call helpers validate properly", () => {
  assert.equal(
    normalizeLiveKitClientUrl("https://demo.livekit.cloud/"),
    "wss://demo.livekit.cloud"
  );
  assert.throws(
    () =>
      validateStartCallInput({
        callerUid: "u1",
        receiverUid: "u1",
        conversationId: "c1",
        callType: "VOICE",
      }),
    /yourself/
  );
  assert.equal(isRingingExpired(1000, 1000), true);
  assert.equal(computeDurationSeconds(10_000, 52_000), 42);
});
