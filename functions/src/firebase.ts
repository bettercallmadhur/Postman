import { getApps, initializeApp } from "firebase-admin/app";
import { Firestore, getFirestore } from "firebase-admin/firestore";
import { getMessaging, Messaging } from "firebase-admin/messaging";
import { FIRESTORE_DATABASE_ID } from "./config";

if (getApps().length === 0) {
  initializeApp();
}

/**
 * Targets Postman's named Firestore database rather than `(default)`.
 */
export const db: Firestore = getFirestore(FIRESTORE_DATABASE_ID);
export const messaging: Messaging = getMessaging();
