import { logger } from "firebase-functions/v2";
import { db, messaging } from "./firebase";

export interface CallNotificationPayload {
  eventType: "incoming_call" | "call_rejected" | "call_missed" | "call_ended";
  callId: string;
  callerUid: string;
  callerName: string;
  receiverUid: string;
  receiverName: string;
  conversationId: string;
  roomName: string;
  callType: "VOICE" | "VIDEO";
  status: string;
  endReason?: string;
}

async function getActiveTokensForUser(uid: string): Promise<{
  tokens: string[];
  docIdsByToken: Map<string, string>;
}> {
  const userSnap = await db.collection("users").doc(uid).get();
  const notificationsEnabled = userSnap.data()?.notificationsEnabled;
  if (notificationsEnabled === false) {
    return { tokens: [], docIdsByToken: new Map() };
  }

  const snap = await db
    .collection("users")
    .doc(uid)
    .collection("fcmTokens")
    .where("active", "==", true)
    .get();

  const docIdsByToken = new Map<string, string>();
  const tokens: string[] = [];

  for (const doc of snap.docs) {
    const token = doc.get("token");
    if (typeof token === "string" && token.trim().length > 0) {
      tokens.push(token);
      docIdsByToken.set(token, doc.id);
    }
  }

  return { tokens, docIdsByToken };
}

export async function sendCallDataNotification(
  targetUid: string,
  payload: CallNotificationPayload
): Promise<void> {
  if (!targetUid) return;

  try {
    const { tokens, docIdsByToken } = await getActiveTokensForUser(targetUid);
    if (tokens.length === 0) return;

    const isIncoming = payload.eventType === "incoming_call";
    const response = await messaging.sendEachForMulticast({
      tokens,
      data: {
        eventType: payload.eventType,
        callId: payload.callId,
        callerUid: payload.callerUid,
        callerName: payload.callerName,
        receiverUid: payload.receiverUid,
        receiverName: payload.receiverName,
        conversationId: payload.conversationId,
        roomName: payload.roomName,
        callType: payload.callType,
        status: payload.status,
        endReason: payload.endReason ?? "",
        sentAtMillis: String(Date.now()),
      },
      android: {
        priority: "high",
        ttl: isIncoming ? 45_000 : 120_000,
      },
    });

    const staleCleanup: Promise<unknown>[] = [];
    response.responses.forEach((res, idx) => {
      if (!res.success) {
        const code = res.error?.code ?? "";
        if (
          code === "messaging/registration-token-not-registered" ||
          code === "messaging/invalid-registration-token"
        ) {
          const token = tokens[idx];
          const docId = docIdsByToken.get(token);
          if (docId) {
            staleCleanup.push(
              db
                .collection("users")
                .doc(targetUid)
                .collection("fcmTokens")
                .doc(docId)
                .delete()
            );
          }
        }
      }
    });

    if (staleCleanup.length > 0) {
      await Promise.allSettled(staleCleanup);
    }
  } catch (err) {
    logger.warn("Failed dispatching call FCM notification", {
      targetUid,
      eventType: payload.eventType,
      callId: payload.callId,
      error: err instanceof Error ? err.message : String(err),
    });
  }
}
