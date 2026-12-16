"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.expireRingingCalls = exports.handleMissedCall = exports.endCall = exports.getLiveKitToken = exports.rejectCall = exports.acceptCall = exports.startCall = void 0;
const firestore_1 = require("firebase-admin/firestore");
const https_1 = require("firebase-functions/v2/https");
const scheduler_1 = require("firebase-functions/v2/scheduler");
const v2_1 = require("firebase-functions/v2");
const config_1 = require("./config");
const firebase_1 = require("./firebase");
const callHelpers_1 = require("./callHelpers");
const livekit_1 = require("./livekit");
const notifications_1 = require("./notifications");
function requireAuthUid(auth) {
    if (!auth?.uid) {
        throw new https_1.HttpsError("unauthenticated", "Authentication is required for call operations.");
    }
    return auth.uid;
}
function requireValidId(raw, fieldName) {
    const value = typeof raw === "string" ? raw.trim() : "";
    if (!value || value.length > 128 || !/^[a-zA-Z0-9_-]+$/.test(value)) {
        throw new https_1.HttpsError("invalid-argument", `Valid ${fieldName} is required.`);
    }
    return value;
}
function getParticipantPair(data) {
    const callerUid = String(data.callerUid ?? data.callerId ?? "");
    const receiverUid = String(data.receiverUid ?? data.calleeId ?? "");
    const callerName = String(data.callerName ?? "Postman User");
    const receiverName = String(data.receiverName ?? data.calleeName ?? "Postman User");
    return { callerUid, receiverUid, callerName, receiverName };
}
function timestampToMillis(value) {
    if (value instanceof firestore_1.Timestamp) {
        return value.toMillis();
    }
    if (value &&
        typeof value === "object" &&
        "toMillis" in value &&
        typeof value.toMillis === "function") {
        return value.toMillis();
    }
    return null;
}
async function expireStaleCallIfNeeded(docRef, nowMs) {
    const expiredPayload = await firebase_1.db.runTransaction(async (tx) => {
        const snap = await tx.get(docRef);
        if (!snap.exists)
            return null;
        const data = snap.data();
        if ((0, callHelpers_1.normalizeCallStatus)(data.status) !== "ringing") {
            return null;
        }
        if (!(0, callHelpers_1.isRingingExpired)(data.expiresAtMillis, nowMs)) {
            return null;
        }
        tx.update(docRef, {
            status: "missed",
            endedAt: firestore_1.FieldValue.serverTimestamp(),
            endedBy: null,
            duration: 0,
            durationSeconds: 0,
            endReason: "no_answer_timeout",
            updatedAt: firestore_1.FieldValue.serverTimestamp(),
        });
        return data;
    });
    if (!expiredPayload)
        return false;
    const { callerUid, receiverUid, callerName, receiverName } = getParticipantPair(expiredPayload);
    const callId = docRef.id;
    const conversationId = String(expiredPayload.conversationId ?? "");
    const roomName = String(expiredPayload.roomName ?? (0, callHelpers_1.buildRoomName)(callId));
    const callType = (0, callHelpers_1.normalizeCallType)(expiredPayload.callType ?? "VOICE");
    await Promise.allSettled([
        (0, notifications_1.sendCallDataNotification)(callerUid, {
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
        (0, notifications_1.sendCallDataNotification)(receiverUid, {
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
exports.startCall = (0, https_1.onCall)({ region: config_1.FUNCTIONS_REGION }, async (request) => {
    const callerUid = requireAuthUid(request.auth);
    let validated;
    try {
        validated = (0, callHelpers_1.validateStartCallInput)({
            callerUid,
            receiverUid: request.data?.receiverUid,
            conversationId: request.data?.conversationId,
            callType: request.data?.callType,
        });
    }
    catch (err) {
        throw new https_1.HttpsError("invalid-argument", err instanceof Error ? err.message : "Invalid call request.");
    }
    const { receiverUid, conversationId, callType } = validated;
    const [conversationSnap, callerUserSnap, receiverUserSnap, callerDirSnap, receiverDirSnap, callerActiveSnap, receiverActiveSnap,] = await Promise.all([
        firebase_1.db.collection("conversations").doc(conversationId).get(),
        firebase_1.db.collection("users").doc(callerUid).get(),
        firebase_1.db.collection("users").doc(receiverUid).get(),
        firebase_1.db.collection("directory").doc(callerUid).get(),
        firebase_1.db.collection("directory").doc(receiverUid).get(),
        firebase_1.db
            .collection("calls")
            .where("participantUids", "array-contains", callerUid)
            .where("status", "in", [...callHelpers_1.ACTIVE_STATUS_VARIANTS])
            .get(),
        firebase_1.db
            .collection("calls")
            .where("participantUids", "array-contains", receiverUid)
            .where("status", "in", [...callHelpers_1.ACTIVE_STATUS_VARIANTS])
            .get(),
    ]);
    if (!conversationSnap.exists) {
        throw new https_1.HttpsError("not-found", "Conversation not found.");
    }
    const convData = conversationSnap.data();
    const memberUids = Array.isArray(convData.memberUids)
        ? convData.memberUids.map(String)
        : [];
    if (!memberUids.includes(callerUid) || !memberUids.includes(receiverUid)) {
        throw new https_1.HttpsError("permission-denied", "Both participants must belong to the conversation.");
    }
    if (!receiverUserSnap.exists && !receiverDirSnap.exists) {
        throw new https_1.HttpsError("not-found", "Call recipient does not exist.");
    }
    const callerBlocked = Array.isArray(callerUserSnap.data()?.blockedUserIds)
        ? callerUserSnap.data().blockedUserIds.map(String)
        : [];
    const receiverBlocked = Array.isArray(receiverUserSnap.data()?.blockedUserIds)
        ? receiverUserSnap.data().blockedUserIds.map(String)
        : [];
    if (callerBlocked.includes(receiverUid) ||
        receiverBlocked.includes(callerUid)) {
        throw new https_1.HttpsError("permission-denied", "Calling is unavailable because one user has blocked the other.");
    }
    const nowMs = Date.now();
    for (const doc of callerActiveSnap.docs) {
        const expired = await expireStaleCallIfNeeded(doc.ref, nowMs);
        if (!expired) {
            throw new https_1.HttpsError("failed-precondition", "You already have an active call in progress.");
        }
    }
    for (const doc of receiverActiveSnap.docs) {
        const expired = await expireStaleCallIfNeeded(doc.ref, nowMs);
        if (!expired) {
            throw new https_1.HttpsError("failed-precondition", "Recipient is currently busy on another call.");
        }
    }
    const callerName = String(callerUserSnap.data()?.displayName ??
        callerDirSnap.data()?.displayName ??
        convData.participantNames?.[callerUid] ??
        "Postman User").slice(0, 80);
    const receiverName = String(receiverDirSnap.data()?.displayName ??
        receiverUserSnap.data()?.displayName ??
        convData.participantNames?.[receiverUid] ??
        "Postman User").slice(0, 80);
    const callRef = firebase_1.db.collection("calls").doc();
    const callId = callRef.id;
    const roomName = (0, callHelpers_1.buildRoomName)(callId);
    const expiresAtMillis = nowMs + (0, config_1.getRingingTimeoutMs)();
    await firebase_1.db.runTransaction(async (tx) => {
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
            createdAt: firestore_1.FieldValue.serverTimestamp(),
            acceptedAt: null,
            endedAt: null,
            endedBy: null,
            duration: 0,
            durationSeconds: 0,
            endReason: null,
            expiresAtMillis,
            updatedAt: firestore_1.FieldValue.serverTimestamp(),
        });
    });
    await (0, notifications_1.sendCallDataNotification)(receiverUid, {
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
});
exports.acceptCall = (0, https_1.onCall)({ region: config_1.FUNCTIONS_REGION }, async (request) => {
    const uid = requireAuthUid(request.auth);
    const callId = requireValidId(request.data?.callId, "callId");
    const callRef = firebase_1.db.collection("calls").doc(callId);
    const nowMs = Date.now();
    const result = await firebase_1.db.runTransaction(async (tx) => {
        const snap = await tx.get(callRef);
        if (!snap.exists) {
            throw new https_1.HttpsError("not-found", "Call session not found.");
        }
        const data = snap.data();
        const { receiverUid } = getParticipantPair(data);
        if (uid !== receiverUid) {
            throw new https_1.HttpsError("permission-denied", "Only the call recipient can accept this call.");
        }
        const currentStatus = (0, callHelpers_1.normalizeCallStatus)(data.status);
        if (currentStatus === "accepted") {
            return {
                callId,
                roomName: String(data.roomName ?? (0, callHelpers_1.buildRoomName)(callId)),
                status: "accepted",
                alreadyAccepted: true,
            };
        }
        if (currentStatus !== "ringing") {
            throw new https_1.HttpsError("failed-precondition", `Call can no longer be accepted (status: ${currentStatus}).`);
        }
        if ((0, callHelpers_1.isRingingExpired)(data.expiresAtMillis, nowMs)) {
            tx.update(callRef, {
                status: "missed",
                endedAt: firestore_1.FieldValue.serverTimestamp(),
                endedBy: null,
                duration: 0,
                durationSeconds: 0,
                endReason: "no_answer_timeout",
                updatedAt: firestore_1.FieldValue.serverTimestamp(),
            });
            throw new https_1.HttpsError("deadline-exceeded", "This call rang out and was marked as missed.");
        }
        const roomName = String(data.roomName ?? (0, callHelpers_1.buildRoomName)(callId));
        tx.update(callRef, {
            status: "accepted",
            roomName,
            acceptedAt: firestore_1.FieldValue.serverTimestamp(),
            updatedAt: firestore_1.FieldValue.serverTimestamp(),
        });
        return {
            callId,
            roomName,
            status: "accepted",
            alreadyAccepted: false,
        };
    });
    return result;
});
exports.rejectCall = (0, https_1.onCall)({ region: config_1.FUNCTIONS_REGION }, async (request) => {
    const uid = requireAuthUid(request.auth);
    const callId = requireValidId(request.data?.callId, "callId");
    const callRef = firebase_1.db.collection("calls").doc(callId);
    const callData = await firebase_1.db.runTransaction(async (tx) => {
        const snap = await tx.get(callRef);
        if (!snap.exists) {
            throw new https_1.HttpsError("not-found", "Call session not found.");
        }
        const data = snap.data();
        const { receiverUid } = getParticipantPair(data);
        if (uid !== receiverUid) {
            throw new https_1.HttpsError("permission-denied", "Only the call recipient can reject this call.");
        }
        const currentStatus = (0, callHelpers_1.normalizeCallStatus)(data.status);
        if ((0, callHelpers_1.isTerminalStatus)(currentStatus)) {
            return { data, changed: false, status: currentStatus };
        }
        if (currentStatus !== "ringing") {
            throw new https_1.HttpsError("failed-precondition", "Only ringing calls can be rejected.");
        }
        tx.update(callRef, {
            status: "rejected",
            endedAt: firestore_1.FieldValue.serverTimestamp(),
            endedBy: uid,
            duration: 0,
            durationSeconds: 0,
            endReason: "rejected_by_receiver",
            updatedAt: firestore_1.FieldValue.serverTimestamp(),
        });
        return { data, changed: true, status: "rejected" };
    });
    if (callData.changed) {
        const { callerUid, receiverUid, callerName, receiverName } = getParticipantPair(callData.data);
        await (0, notifications_1.sendCallDataNotification)(callerUid, {
            eventType: "call_rejected",
            callId,
            callerUid,
            callerName,
            receiverUid,
            receiverName,
            conversationId: String(callData.data.conversationId ?? ""),
            roomName: String(callData.data.roomName ?? (0, callHelpers_1.buildRoomName)(callId)),
            callType: (0, callHelpers_1.normalizeCallType)(callData.data.callType ?? "VOICE"),
            status: "rejected",
            endReason: "rejected_by_receiver",
        });
    }
    return {
        callId,
        status: callData.status,
    };
});
exports.getLiveKitToken = (0, https_1.onCall)({
    region: config_1.FUNCTIONS_REGION,
    secrets: [config_1.LIVEKIT_API_KEY, config_1.LIVEKIT_API_SECRET, config_1.LIVEKIT_URL],
}, async (request) => {
    const uid = requireAuthUid(request.auth);
    const callId = requireValidId(request.data?.callId, "callId");
    const apiKey = config_1.LIVEKIT_API_KEY.value().trim();
    const apiSecret = config_1.LIVEKIT_API_SECRET.value().trim();
    const livekitUrl = config_1.LIVEKIT_URL.value().trim();
    if (!apiKey || !apiSecret || !livekitUrl) {
        throw new https_1.HttpsError("failed-precondition", "LiveKit server secrets are not configured on Firebase Functions.");
    }
    const callSnap = await firebase_1.db.collection("calls").doc(callId).get();
    if (!callSnap.exists) {
        throw new https_1.HttpsError("not-found", "Call session not found.");
    }
    const data = callSnap.data();
    const { callerUid, receiverUid, callerName, receiverName } = getParticipantPair(data);
    if (uid !== callerUid && uid !== receiverUid) {
        throw new https_1.HttpsError("permission-denied", "You are not an authorized participant of this call.");
    }
    const status = (0, callHelpers_1.normalizeCallStatus)(data.status);
    if (status !== "accepted") {
        throw new https_1.HttpsError("failed-precondition", `LiveKit token is only issued for accepted calls (current status: ${status}).`);
    }
    const roomName = String(data.roomName ?? "").trim();
    if (!roomName) {
        throw new https_1.HttpsError("internal", "Call roomName is missing.");
    }
    const participantName = uid === callerUid ? callerName : receiverName;
    const token = await (0, livekit_1.createScopedLiveKitToken)({
        apiKey,
        apiSecret,
        identity: uid,
        name: participantName,
        roomName,
        ttlSeconds: config_1.LIVEKIT_TOKEN_TTL_SECONDS,
    });
    return {
        token,
        url: (0, livekit_1.normalizeLiveKitClientUrl)(livekitUrl),
        roomName,
        identity: uid,
        expiresInSeconds: config_1.LIVEKIT_TOKEN_TTL_SECONDS,
    };
});
exports.endCall = (0, https_1.onCall)({
    region: config_1.FUNCTIONS_REGION,
    secrets: [config_1.LIVEKIT_API_KEY, config_1.LIVEKIT_API_SECRET, config_1.LIVEKIT_URL],
}, async (request) => {
    const uid = requireAuthUid(request.auth);
    const callId = requireValidId(request.data?.callId, "callId");
    const requestedReason = typeof request.data?.endReason === "string"
        ? request.data.endReason.trim().slice(0, 64)
        : "";
    const callRef = firebase_1.db.collection("calls").doc(callId);
    const nowMs = Date.now();
    const outcome = await firebase_1.db.runTransaction(async (tx) => {
        const snap = await tx.get(callRef);
        if (!snap.exists) {
            throw new https_1.HttpsError("not-found", "Call session not found.");
        }
        const data = snap.data();
        const { callerUid, receiverUid } = getParticipantPair(data);
        if (uid !== callerUid && uid !== receiverUid) {
            throw new https_1.HttpsError("permission-denied", "Only call participants can end this call.");
        }
        const currentStatus = (0, callHelpers_1.normalizeCallStatus)(data.status);
        if ((0, callHelpers_1.isTerminalStatus)(currentStatus)) {
            return {
                data,
                changed: false,
                finalStatus: currentStatus,
                duration: Number(data.duration ?? data.durationSeconds ?? 0),
                endReason: String(data.endReason ?? ""),
            };
        }
        const acceptedAtMs = timestampToMillis(data.acceptedAt);
        const duration = currentStatus === "accepted"
            ? (0, callHelpers_1.computeDurationSeconds)(acceptedAtMs, nowMs)
            : 0;
        const endReason = requestedReason ||
            (currentStatus === "ringing" ? "cancelled_by_caller" : "completed");
        tx.update(callRef, {
            status: "ended",
            endedAt: firestore_1.FieldValue.serverTimestamp(),
            endedBy: uid,
            duration,
            durationSeconds: duration,
            endReason,
            updatedAt: firestore_1.FieldValue.serverTimestamp(),
        });
        return {
            data,
            changed: true,
            finalStatus: "ended",
            duration,
            endReason,
        };
    });
    const { callerUid, receiverUid, callerName, receiverName } = getParticipantPair(outcome.data);
    const roomName = String(outcome.data.roomName ?? (0, callHelpers_1.buildRoomName)(callId));
    if (outcome.changed) {
        await (0, livekit_1.cleanupLiveKitRoom)({
            url: config_1.LIVEKIT_URL.value().trim(),
            apiKey: config_1.LIVEKIT_API_KEY.value().trim(),
            apiSecret: config_1.LIVEKIT_API_SECRET.value().trim(),
            roomName,
            participantUids: [callerUid, receiverUid],
        });
        const peerUid = uid === callerUid ? receiverUid : callerUid;
        await (0, notifications_1.sendCallDataNotification)(peerUid, {
            eventType: "call_ended",
            callId,
            callerUid,
            callerName,
            receiverUid,
            receiverName,
            conversationId: String(outcome.data.conversationId ?? ""),
            roomName,
            callType: (0, callHelpers_1.normalizeCallType)(outcome.data.callType ?? "VOICE"),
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
});
exports.handleMissedCall = (0, https_1.onCall)({ region: config_1.FUNCTIONS_REGION }, async (request) => {
    const uid = requireAuthUid(request.auth);
    const callId = requireValidId(request.data?.callId, "callId");
    const callRef = firebase_1.db.collection("calls").doc(callId);
    const nowMs = Date.now();
    const snap = await callRef.get();
    if (!snap.exists) {
        throw new https_1.HttpsError("not-found", "Call session not found.");
    }
    const data = snap.data();
    const { callerUid, receiverUid } = getParticipantPair(data);
    if (uid !== callerUid && uid !== receiverUid) {
        throw new https_1.HttpsError("permission-denied", "Only call participants can check missed-call timeout.");
    }
    const markedMissed = await expireStaleCallIfNeeded(callRef, nowMs);
    const latestSnap = await callRef.get();
    const latestStatus = (0, callHelpers_1.normalizeCallStatus)(latestSnap.data()?.status);
    return {
        callId,
        markedMissed,
        status: latestStatus,
    };
});
exports.expireRingingCalls = (0, scheduler_1.onSchedule)({
    region: config_1.FUNCTIONS_REGION,
    schedule: "every 1 minutes",
}, async () => {
    const nowMs = Date.now();
    const staleSnap = await firebase_1.db
        .collection("calls")
        .where("status", "in", ["ringing", "RINGING"])
        .where("expiresAtMillis", "<=", nowMs)
        .limit(100)
        .get();
    if (staleSnap.empty)
        return;
    let expiredCount = 0;
    for (const doc of staleSnap.docs) {
        const changed = await expireStaleCallIfNeeded(doc.ref, nowMs);
        if (changed)
            expiredCount += 1;
    }
    v2_1.logger.info("Expired stale ringing calls", { expiredCount });
});
//# sourceMappingURL=calls.js.map