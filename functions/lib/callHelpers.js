"use strict";
Object.defineProperty(exports, "__esModule", { value: true });
exports.TERMINAL_STATUS_VARIANTS = exports.ACTIVE_STATUS_VARIANTS = void 0;
exports.normalizeCallStatus = normalizeCallStatus;
exports.isTerminalStatus = isTerminalStatus;
exports.normalizeCallType = normalizeCallType;
exports.validateStartCallInput = validateStartCallInput;
exports.buildRoomName = buildRoomName;
exports.isRingingExpired = isRingingExpired;
exports.computeDurationSeconds = computeDurationSeconds;
exports.ACTIVE_STATUS_VARIANTS = [
    "ringing",
    "accepted",
    "RINGING",
    "CONNECTED",
];
exports.TERMINAL_STATUS_VARIANTS = [
    "rejected",
    "ended",
    "missed",
    "DECLINED",
    "ENDED",
    "MISSED",
];
function normalizeCallStatus(raw) {
    const value = typeof raw === "string" ? raw.trim().toLowerCase() : "";
    switch (value) {
        case "ringing":
            return "ringing";
        case "accepted":
        case "connected":
            return "accepted";
        case "rejected":
        case "declined":
            return "rejected";
        case "missed":
            return "missed";
        case "ended":
        default:
            return "ended";
    }
}
function isTerminalStatus(raw) {
    const normalized = normalizeCallStatus(raw);
    return (normalized === "rejected" ||
        normalized === "ended" ||
        normalized === "missed");
}
function normalizeCallType(raw) {
    const value = typeof raw === "string" ? raw.trim().toUpperCase() : "";
    if (value !== "VOICE" && value !== "VIDEO") {
        throw new Error("Invalid callType. Expected VOICE or VIDEO.");
    }
    return value;
}
function validateStartCallInput(input) {
    const receiverUid = typeof input.receiverUid === "string" ? input.receiverUid.trim() : "";
    const conversationId = typeof input.conversationId === "string" ? input.conversationId.trim() : "";
    if (!input.callerUid) {
        throw new Error("Authentication required.");
    }
    if (!receiverUid || receiverUid.length > 128) {
        throw new Error("Valid receiverUid is required.");
    }
    if (receiverUid === input.callerUid) {
        throw new Error("Cannot place a call to yourself.");
    }
    if (!conversationId || conversationId.length > 128) {
        throw new Error("Valid conversationId is required.");
    }
    const callType = normalizeCallType(input.callType);
    return {
        callerUid: input.callerUid,
        receiverUid,
        conversationId,
        callType,
    };
}
function buildRoomName(callId) {
    const safeId = callId.replace(/[^a-zA-Z0-9_-]/g, "");
    return `postman_call_${safeId}`;
}
function isRingingExpired(expiresAtMillis, nowMs) {
    return (typeof expiresAtMillis === "number" &&
        Number.isFinite(expiresAtMillis) &&
        expiresAtMillis > 0 &&
        nowMs >= expiresAtMillis);
}
function computeDurationSeconds(acceptedAtMs, endedAtMs) {
    if (acceptedAtMs == null || !Number.isFinite(acceptedAtMs)) {
        return 0;
    }
    const diffSec = Math.round((endedAtMs - acceptedAtMs) / 1000);
    return Math.max(0, Math.min(86400, diffSec));
}
//# sourceMappingURL=callHelpers.js.map