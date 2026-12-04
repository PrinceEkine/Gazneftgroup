import { initializeApp } from 'firebase/app';
import { getAuth } from 'firebase/auth';
import { getFirestore } from 'firebase/firestore';
import fallbackConfig from '../../firebase-applet-config.json';

// Env-first config: production injects real values through VITE_* variables
// (the committed JSON holds placeholders only — real keys never ship in git).
// Local dev without env vars falls back to the JSON file.
const firebaseConfig = {
    apiKey: import.meta.env.VITE_FIREBASE_API_KEY || fallbackConfig.apiKey,
    authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN || fallbackConfig.authDomain,
    projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID || fallbackConfig.projectId,
    storageBucket: import.meta.env.VITE_FIREBASE_STORAGE_BUCKET || fallbackConfig.storageBucket,
    messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID || fallbackConfig.messagingSenderId,
    appId: import.meta.env.VITE_FIREBASE_APP_ID || fallbackConfig.appId,
    firestoreDatabaseId: import.meta.env.VITE_FIRESTORE_DATABASE_ID || fallbackConfig.firestoreDatabaseId,
};
// Fail-fast misconfiguration check: with placeholders committed to git, a
// missing env var would otherwise surface as mysteriously hanging reads and
// writes (the Firestore SDK retries a nonexistent database indefinitely).
const requiredKeys = ["apiKey", "authDomain", "projectId", "appId", "firestoreDatabaseId"];
const missingKeys = requiredKeys.filter((k) => !firebaseConfig[k] || firebaseConfig[k].includes("YOUR_"));
export const firebaseConfigError = missingKeys.length > 0
    ? `Firebase is not configured (${missingKeys.join(", ")}). Set the VITE_FIREBASE_* variables and redeploy.`
    : null;
const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const db = getFirestore(app, firebaseConfig.firestoreDatabaseId);
export default app;
