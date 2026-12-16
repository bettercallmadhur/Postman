import {
  applicationDefault,
  cert,
  getApps,
  initializeApp,
  ServiceAccount,
} from "firebase-admin/app";
import { Auth, getAuth } from "firebase-admin/auth";
import { Firestore, getFirestore } from "firebase-admin/firestore";
import { getMessaging, Messaging } from "firebase-admin/messaging";
import { getFirestoreDatabaseId } from "./config";

function parseServiceAccountFromEnv(): ServiceAccount | null {
  const raw = (process.env.FIREBASE_SERVICE_ACCOUNT_JSON ?? "").trim();
  if (!raw) return null;

  let jsonText = raw;
  if (!raw.startsWith("{")) {
    // Support base64-encoded service account JSON (common on free Node hosts)
    jsonText = Buffer.from(raw, "base64").toString("utf8");
  }

  const parsed = JSON.parse(jsonText) as ServiceAccount & {
    project_id?: string;
    client_email?: string;
    private_key?: string;
  };
  if (parsed.private_key) {
    parsed.private_key = parsed.private_key.replace(/\\n/g, "\n");
  }
  return parsed;
}

if (getApps().length === 0) {
  const serviceAccount = parseServiceAccountFromEnv();
  if (serviceAccount) {
    initializeApp({ credential: cert(serviceAccount) });
  } else {
    initializeApp({ credential: applicationDefault() });
  }
}

export const db: Firestore = getFirestore(getFirestoreDatabaseId());
export const adminAuth: Auth = getAuth();
export const messaging: Messaging = getMessaging();
