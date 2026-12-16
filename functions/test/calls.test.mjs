import { test } from "node:test";
import assert from "node:assert/strict";
import { TokenVerifier } from "livekit-server-sdk";
import {
  buildRoomName,
  computeDurationSeconds,
  isRingingExpired,
  isTerminalStatus,
  normalizeCallStatus,
  validateStartCallInput,
} from "../lib/callHelpers.js";
import {
  createScopedLiveKitToken,
  normalizeLiveKitClientUrl,
  normalizeLiveKitHttpUrl,
} from "../lib/livekit.js";

test("LiveKit URL normalization converts http/https and ws/wss properly", () => {
  assert.equal(
    normalizeLiveKitClientUrl("https://postman-demo.livekit.cloud/"),
    "wss://postman-demo.livekit.cloud"
  );
  assert.equal(
    normalizeLiveKitClientUrl("wss://postman-demo.livekit.cloud"),
    "wss://postman-demo.livekit.cloud"
  );
  assert.equal(
    normalizeLiveKitHttpUrl("wss://postman-demo.livekit.cloud/"),
    "https://postman-demo.livekit.cloud"
  );
});

test("createScopedLiveKitToken signs short-lived room-scoped JWT", async () => {
  const apiKey = "APItestKey123456";
  const apiSecret = "secretTestKeyMustBeLongEnoughForHS256Signing12345";
  const roomName = buildRoomName("call_abc_123");

  const jwt = await createScopedLiveKitToken({
    apiKey,
    apiSecret,
    identity: "uid_alice",
    name: "Alice",
    roomName,
    ttlSeconds: 900,
  });

  const verifier = new TokenVerifier(apiKey, apiSecret);
  const claims = await verifier.verify(jwt);

  assert.equal(claims.sub, "uid_alice");
  assert.equal(claims.name, "Alice");
  assert.equal(claims.video?.room, roomName);
  assert.equal(claims.video?.roomJoin, true);
  assert.equal(claims.video?.canPublish, true);
  assert.equal(claims.video?.canSubscribe, true);
});

test("validateStartCallInput prevents self-calling and invalid call types", () => {
  assert.throws(
    () =>
      validateStartCallInput({
        callerUid: "uid_1",
        receiverUid: "uid_1",
        conversationId: "conv_1",
        callType: "VOICE",
      }),
    /yourself/
  );

  assert.throws(
    () =>
      validateStartCallInput({
        callerUid: "uid_1",
        receiverUid: "uid_2",
        conversationId: "conv_1",
        callType: "HOLOGRAM",
      }),
    /Invalid callType/
  );

  const valid = validateStartCallInput({
    callerUid: "uid_1",
    receiverUid: "uid_2",
    conversationId: "conv_1",
    callType: "video",
  });
  assert.equal(valid.callType, "VIDEO");
});

test("call status normalization, expiration, and duration calculations", () => {
  assert.equal(normalizeCallStatus("RINGING"), "ringing");
  assert.equal(normalizeCallStatus("CONNECTED"), "accepted");
  assert.equal(normalizeCallStatus("DECLINED"), "rejected");
  assert.equal(isTerminalStatus("accepted"), false);
  assert.equal(isTerminalStatus("rejected"), true);
  assert.equal(isTerminalStatus("ended"), true);
  assert.equal(isTerminalStatus("missed"), true);

  assert.equal(computeDurationSeconds(1_000_000, 1_042_000), 42);
  assert.equal(computeDurationSeconds(null, 1_042_000), 0);
  assert.equal(isRingingExpired(1_000, 2_000), true);
  assert.equal(isRingingExpired(5_000, 2_000), false);
});
