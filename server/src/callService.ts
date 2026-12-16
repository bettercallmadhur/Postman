import { FieldValue, Timestamp } from "firebase-admin/firestore";
import {
  ACTIVE_STATUS_VARIANTS,
  buildRoomName,
  computeDurationSeconds,
  isRingingExpired,
  isTerminalStatus,
  normalizeCallStatus,
  normalizeCallType,
  validateStartCallInput,
} from "./callHelpers";
import {
  LIVEKIT_TOKEN_TTL_SECONDS,
  getLiveKitConfig,
  getRingingTimeoutMs,
} from "./config";
import { db } from "./firebase";
import {
  cleanupLiveKitRoom,
  createScopedLiveKitToken,
  normalizeLiveKitClientUrl,
} from "./livekit";
import { sendCallDataNotification } from "./notifications";

export class CallApiError extends Error {
  constructor(
    public readonly httpStatus: number,
    public readonly code: string,
    message: string
  ) {
    super(message);
    this.name = "CallApiError";
  }
}

function requireValidId(raw: unknown, fieldName: string): string {
  const value = typeof raw === "string" ? raw.trim() : "";
  if (!value || value.length > 128 || !/^[a-zA-Z0-9_-]+$/.test(value)) {
    throw new CallApiError(
      400,
      "invalid-argument",
      `Valid ${fieldName} is required.`
    );
  }
  return value;
}

function getParticipantPair(data: FirebaseFirestore.DocumentData): {
  callerUid: string;
  receiverUid: string;
  callerName: string;
  receiverName: string;
} {
  const callerUid = String(data.callerUid ?? data.callerId ?? "");
  const receiverUid = String(data.receiverUid ?? data.calleeId ?? "");
  const callerName = String(data.callerName ?? "Postman User");
  const receiverName = String(data.receiverName ?? data.calleeName ?? "Postman User");
  return { callerUid, receiverUid, callerName, receiverName };
}

function timestampToMillis(value: unknown): number | null {
  if (value instanceof Timestamp) {
    return value.toMillis();
  }
  if (
    value &&
    typeof value === "object" &&
    "toMillis" in value &&
    typeof (value as { toMillis: unknown }).toMillis === "function"
  ) {
    return (value as { toMillis: () => number }).toMillis();
  }
  return null;
}

export async function expireStaleCallIfNeeded(
  docRef: FirebaseFirestore.DocumentReference,
  nowMs: number
): Promise<boolean> {
  const expiredPayload = await db.runTransaction(async (tx) => {
    const snap = await tx.get(docRef);
    if (!snap.exists) return null;
    const data = snap.data()!;
    if (normalizeCallStatus(data.status) !== "ringing") {
      return null;
    }
    if (!isRingingExpired(data.expiresAtMillis, nowMs)) {
      return null;
    }
    tx.update(docRef, {
      status: "missed",
      endedAt: FieldValue.serverTimestamp(),
      endedBy: null,
      duration: 0,
      durationSeconds: 0,
      endReason: "no_answer_timeout",
      updatedAt: FieldValue.serverTimestamp(),
    });
    return data;
  });

  if (!expiredPayload) return false;

  const { callerUid, receiverUid, callerName, receiverName } =
    getParticipantPair(expiredPayload);
  const callId = docRef.id;
  const conversationId = String(expiredPayload.conversationId ?? "");
  const roomName = String(expiredPayload.roomName ?? buildRoomName(callId));
  const callType = normalizeCallType(expiredPayload.callType ?? "VOICE");

  await Promise.allSettled([
    sendCallDataNotification(callerUid, {
      eventType: "call_missed",
      callId,
      callerUid,
      callerName,
      receiverUid,
      receiverName,
      conversationId,
      roomName,
      callType,
      status: "missed",
      endReason: "no_answer_timeout",
    }),
    sendCallDataNotification(receiverUid, {
      eventType: "call_missed",
      callId,
      callerUid,
      callerName,
      receiverUid,
      receiverName,
      conversationId,
      roomName,
      callType,
      status: "missed",
      endReason: "no_answer_timeout",
    }),
  ]);

  return true;
}

export async function handleStartCall(
  callerUid: string,
  body: Record<string, unknown>
) {
  let validated;
  try {
    validated = validateStartCallInput({
      callerUid,
      receiverUid: body?.receiverUid,
      conversationId: body?.conversationId,
      callType: body?.callType,
    });
  } catch (err) {
    throw new CallApiError(
      400,
      "invalid-argument",
      err instanceof Error ? err.message : "Invalid call request."
    );
  }

  const { receiverUid, conversationId, callType } = validated;

  const [
    conversationSnap,
    callerUserSnap,
    receiverUserSnap,
    callerDirSnap,
    receiverDirSnap,
    callerActiveSnap,
    receiverActiveSnap,
  ] = await Promise.all([
    db.collection("conversations").doc(conversationId).get(),
    db.collection("users").doc(callerUid).get(),
    db.collection("users").doc(receiverUid).get(),
    db.collection("directory").doc(callerUid).get(),
    db.collection("directory").doc(receiverUid).get(),
    db
      .collection("calls")
      .where("participantUids", "array-contains", callerUid)
      .where("status", "in", [...ACTIVE_STATUS_VARIANTS])
      .get(),
    db
      .collection("calls")
      .where("participantUids", "array-contains", receiverUid)
      .where("status", "in", [...ACTIVE_STATUS_VARIANTS])
      .get(),
  ]);

  if (!conversationSnap.exists) {
    throw new CallApiError(404, "not-found", "Conversation not found.");
  }

  const convData = conversationSnap.data()!;
  const memberUids = Array.isArray(convData.memberUids)
    ? convData.memberUids.map(String)
    : [];

  if (!memberUids.includes(callerUid) || !memberUids.includes(receiverUid)) {
    throw new CallApiError(
      403,
      "permission-denied",
      "Both participants must belong to the conversation."
    );
  }

  if (!receiverUserSnap.exists && !receiverDirSnap.exists) {
    throw new CallApiError(404, "not-found", "Call recipient does not exist.");
  }

  const callerBlocked = Array.isArray(callerUserSnap.data()?.blockedUserIds)
    ? callerUserSnap.data()!.blockedUserIds.map(String)
    : [];
  const receiverBlocked = Array.isArray(
    receiverUserSnap.data()?.blockedUserIds
  )
    ? receiverUserSnap.data()!.blockedUserIds.map(String)
    : [];

  if (
    callerBlocked.includes(receiverUid) ||
    receiverBlocked.includes(callerUid)
  ) {
    throw new CallApiError(
      403,
      "permission-denied",
      "Calling is unavailable because one user has blocked the other."
    );
  }

  const nowMs = Date.now();
  for (const doc of callerActiveSnap.docs) {
    const expired = await expireStaleCallIfNeeded(doc.ref, nowMs);
    if (!expired) {
      throw new CallApiError(
        412,
        "failed-precondition",
        "You already have an active call in progress."
      );
    }
  }

  for (const doc of receiverActiveSnap.docs) {
    const expired = await expireStaleCallIfNeeded(doc.ref, nowMs);
    if (!expired) {
      throw new CallApiError(
        412,
        "failed-precondition",
        "Recipient is currently busy on another call."
      );
    }
  }

  const callerName = String(
    callerUserSnap.data()?.displayName ??
      callerDirSnap.data()?.displayName ??
      convData.participantNames?.[callerUid] ??
      "Postman User"
  ).slice(0, 80);

  const receiverName = String(
    receiverDirSnap.data()?.displayName ??
      receiverUserSnap.data()?.displayName ??
      convData.participantNames?.[receiverUid] ??
      "Postman User"
  ).slice(0, 80);

  const callRef = db.collection("calls").doc();
  const callId = callRef.id;
  const roomName = buildRoomName(callId);
  const expiresAtMillis = nowMs + getRingingTimeoutMs();

  await db.runTransaction(async (tx) => {
    tx.set(callRef, {
      callId,
      callerUid,
      receiverUid,
      callerId: callerUid,
      calleeId: receiverUid,
      callerName,
      receiverName,
      calleeName: receiverName,
      participantUids: [callerUid, receiverUid],
      conversationId,
      roomName,
      callType,
      status: "ringing",
      createdAt: FieldValue.serverTimestamp(),
      acceptedAt: null,
      endedAt: null,
      endedBy: null,
      duration: 0,
      durationSeconds: 0,
      endReason: null,
      expiresAtMillis,
      updatedAt: FieldValue.serverTimestamp(),
    });
  });

  await sendCallDataNotification(receiverUid, {
    eventType: "incoming_call",
    callId,
    callerUid,
    callerName,
    receiverUid,
    receiverName,
    conversationId,
    roomName,
    callType,
    status: "ringing",
  });

  return {
    callId,
    roomName,
    conversationId,
    callType,
    status: "ringing",
    expiresAtMillis,
  };
}

export async function handleAcceptCall(
  uid: string,
  body: Record<string, unknown>
) {
  const callId = requireValidId(body?.callId, "callId");
  const callRef = db.collection("calls").doc(callId);
  const nowMs = Date.now();

  return db.runTransaction(async (tx) => {
    const snap = await tx.get(callRef);
    if (!snap.exists) {
      throw new CallApiError(404, "not-found", "Call session not found.");
    }

    const data = snap.data()!;
    const { receiverUid } = getParticipantPair(data);
    if (uid !== receiverUid) {
      throw new CallApiError(
        403,
        "permission-denied",
        "Only the call recipient can accept this call."
      );
    }

    const currentStatus = normalizeCallStatus(data.status);
    if (currentStatus === "accepted") {
      return {
        callId,
        roomName: String(data.roomName ?? buildRoomName(callId)),
        status: "accepted",
        alreadyAccepted: true,
      };
    }

    if (currentStatus !== "ringing") {
      throw new CallApiError(
        412,
        "failed-precondition",
        `Call can no longer be accepted (status: ${currentStatus}).`
      );
    }

    if (isRingingExpired(data.expiresAtMillis, nowMs)) {
      tx.update(callRef, {
        status: "missed",
        endedAt: FieldValue.serverTimestamp(),
        endedBy: null,
        duration: 0,
        durationSeconds: 0,
        endReason: "no_answer_timeout",
        updatedAt: FieldValue.serverTimestamp(),
      });
      throw new CallApiError(
        408,
        "deadline-exceeded",
        "This call rang out and was marked as missed."
      );
    }

    const roomName = String(data.roomName ?? buildRoomName(callId));
    tx.update(callRef, {
      status: "accepted",
      roomName,
      acceptedAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });

    return {
      callId,
      roomName,
      status: "accepted",
      alreadyAccepted: false,
    };
  });
}

export async function handleRejectCall(
  uid: string,
  body: Record<string, unknown>
) {
  const callId = requireValidId(body?.callId, "callId");
  const callRef = db.collection("calls").doc(callId);

  const callData = await db.runTransaction(async (tx) => {
    const snap = await tx.get(callRef);
    if (!snap.exists) {
      throw new CallApiError(404, "not-found", "Call session not found.");
    }

    const data = snap.data()!;
    const { receiverUid } = getParticipantPair(data);
    if (uid !== receiverUid) {
      throw new CallApiError(
        403,
        "permission-denied",
        "Only the call recipient can reject this call."
      );
    }

    const currentStatus = normalizeCallStatus(data.status);
    if (isTerminalStatus(currentStatus)) {
      return { data, changed: false, status: currentStatus };
    }

    if (currentStatus !== "ringing") {
      throw new CallApiError(
        412,
        "failed-precondition",
        "Only ringing calls can be rejected."
      );
    }

    tx.update(callRef, {
      status: "rejected",
      endedAt: FieldValue.serverTimestamp(),
      endedBy: uid,
      duration: 0,
      durationSeconds: 0,
      endReason: "rejected_by_receiver",
      updatedAt: FieldValue.serverTimestamp(),
    });

    return { data, changed: true, status: "rejected" };
  });

  if (callData.changed) {
    const { callerUid, receiverUid, callerName, receiverName } =
      getParticipantPair(callData.data);
    await sendCallDataNotification(callerUid, {
      eventType: "call_rejected",
      callId,
      callerUid,
      callerName,
      receiverUid,
      receiverName,
      conversationId: String(callData.data.conversationId ?? ""),
      roomName: String(callData.data.roomName ?? buildRoomName(callId)),
      callType: normalizeCallType(callData.data.callType ?? "VOICE"),
      status: "rejected",
      endReason: "rejected_by_receiver",
    });
  }

  return {
    callId,
    status: callData.status,
  };
}

export async function handleGetLiveKitToken(
  uid: string,
  body: Record<string, unknown>
) {
  const callId = requireValidId(body?.callId, "callId");
  const { apiKey, apiSecret, url: livekitUrl } = getLiveKitConfig();

  if (!apiKey || !apiSecret || !livekitUrl) {
    throw new CallApiError(
      503,
      "failed-precondition",
      "LiveKit server secrets (LIVEKIT_API_KEY, LIVEKIT_API_SECRET, LIVEKIT_URL) are not set on the server."
    );
  }

  const callSnap = await db.collection("calls").doc(callId).get();
  if (!callSnap.exists) {
    throw new CallApiError(404, "not-found", "Call session not found.");
  }

  const data = callSnap.data()!;
  const { callerUid, receiverUid, callerName, receiverName } =
    getParticipantPair(data);

  if (uid !== callerUid && uid !== receiverUid) {
    throw new CallApiError(
      403,
      "permission-denied",
      "You are not an authorized participant of this call."
    );
  }

  const status = normalizeCallStatus(data.status);
  if (status !== "accepted") {
    throw new CallApiError(
      412,
      "failed-precondition",
      `LiveKit token is only issued for accepted calls (current status: ${status}).`
    );
  }

  const roomName = String(data.roomName ?? "").trim();
  if (!roomName) {
    throw new CallApiError(500, "internal", "Call roomName is missing.");
  }

  const participantName = uid === callerUid ? callerName : receiverName;
  const token = await createScopedLiveKitToken({
    apiKey,
    apiSecret,
    identity: uid,
    name: participantName,
    roomName,
    ttlSeconds: LIVEKIT_TOKEN_TTL_SECONDS,
  });

  return {
    token,
    url: normalizeLiveKitClientUrl(livekitUrl),
    roomName,
    identity: uid,
    expiresInSeconds: LIVEKIT_TOKEN_TTL_SECONDS,
  };
}

export async function handleEndCall(
  uid: string,
  body: Record<string, unknown>
) {
  const callId = requireValidId(body?.callId, "callId");
  const requestedReason =
    typeof body?.endReason === "string"
      ? body.endReason.trim().slice(0, 64)
      : "";

  const callRef = db.collection("calls").doc(callId);
  const nowMs = Date.now();

  const outcome = await db.runTransaction(async (tx) => {
    const snap = await tx.get(callRef);
    if (!snap.exists) {
      throw new CallApiError(404, "not-found", "Call session not found.");
    }

    const data = snap.data()!;
    const { callerUid, receiverUid } = getParticipantPair(data);
    if (uid !== callerUid && uid !== receiverUid) {
      throw new CallApiError(
        403,
        "permission-denied",
        "Only call participants can end this call."
      );
    }

    const currentStatus = normalizeCallStatus(data.status);
    if (isTerminalStatus(currentStatus)) {
      return {
        data,
        changed: false,
        finalStatus: currentStatus,
        duration: Number(data.duration ?? data.durationSeconds ?? 0),
        endReason: String(data.endReason ?? ""),
      };
    }

    const acceptedAtMs = timestampToMillis(data.acceptedAt);
    const duration =
      currentStatus === "accepted"
        ? computeDurationSeconds(acceptedAtMs, nowMs)
        : 0;
    const endReason =
      requestedReason ||
      (currentStatus === "ringing" ? "cancelled_by_caller" : "completed");

    tx.update(callRef, {
      status: "ended",
      endedAt: FieldValue.serverTimestamp(),
      endedBy: uid,
      duration,
      durationSeconds: duration,
      endReason,
      updatedAt: FieldValue.serverTimestamp(),
    });

    return {
      data,
      changed: true,
      finalStatus: "ended" as const,
      duration,
      endReason,
    };
  });

  const { callerUid, receiverUid, callerName, receiverName } =
    getParticipantPair(outcome.data);
  const roomName = String(outcome.data.roomName ?? buildRoomName(callId));

  if (outcome.changed) {
    const { apiKey, apiSecret, url } = getLiveKitConfig();
    await cleanupLiveKitRoom({
      url,
      apiKey,
      apiSecret,
      roomName,
      participantUids: [callerUid, receiverUid],
    });

    const peerUid = uid === callerUid ? receiverUid : callerUid;
    await sendCallDataNotification(peerUid, {
      eventType: "call_ended",
      callId,
      callerUid,
      callerName,
      receiverUid,
      receiverName,
      conversationId: String(outcome.data.conversationId ?? ""),
      roomName,
      callType: normalizeCallType(outcome.data.callType ?? "VOICE"),
      status: "ended",
      endReason: outcome.endReason,
    });
  }

  return {
    callId,
    status: outcome.finalStatus,
    duration: outcome.duration,
    endReason: outcome.endReason,
  };
}

export async function handleMissedCallCheck(
  uid: string,
  body: Record<string, unknown>
) {
  const callId = requireValidId(body?.callId, "callId");
  const callRef = db.collection("calls").doc(callId);
  const nowMs = Date.now();

  const snap = await callRef.get();
  if (!snap.exists) {
    throw new CallApiError(404, "not-found", "Call session not found.");
  }

  const data = snap.data()!;
  const { callerUid, receiverUid } = getParticipantPair(data);
  if (uid !== callerUid && uid !== receiverUid) {
    throw new CallApiError(
      403,
      "permission-denied",
      "Only call participants can check missed-call timeout."
    );
  }

  const markedMissed = await expireStaleCallIfNeeded(callRef, nowMs);
  const latestSnap = await callRef.get();
  const latestStatus = normalizeCallStatus(latestSnap.data()?.status);

  return {
    callId,
    markedMissed,
    status: latestStatus,
  };
}

export async function sweepExpiredRingingCalls(): Promise<number> {
  const nowMs = Date.now();
  const staleSnap = await db
    .collection("calls")
    .where("status", "in", ["ringing", "RINGING"])
    .where("expiresAtMillis", "<=", nowMs)
    .limit(100)
    .get();

  if (staleSnap.empty) return 0;

  let expiredCount = 0;
  for (const doc of staleSnap.docs) {
    const changed = await expireStaleCallIfNeeded(doc.ref, nowMs);
    if (changed) expiredCount += 1;
  }
  return expiredCount;
}
