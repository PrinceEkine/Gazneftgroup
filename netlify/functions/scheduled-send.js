import { cert, getApps, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";

// Sweep every 15 minutes for drafts whose scheduled time has come.
export const config = {
  schedule: "*/15 * * * *",
};

function adminDb() {
  const inlineJson = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
  if (!inlineJson) throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON is not set");
  const app =
    getApps().length > 0
      ? getApps()[0]
      : initializeApp({ credential: cert(JSON.parse(inlineJson)) });
  const databaseId = process.env.FIRESTORE_DATABASE_ID ?? "ai-studio-8d1e68ad-6f15-40e6-9245-d509752bfc2d";
  return getFirestore(app, databaseId);
}

/**
 * Sends due scheduled drafts. Query is single-field on purpose: a compound
 * collectionGroup query would need a composite index, while scheduled drafts
 * are few enough to filter by time in code.
 */
export default async () => {
  const nowIso = new Date().toISOString();
  const proxyBase = (process.env.APP_URL || "https://gazneftgroup.netlify.app").replace(/\/$/, "");
  const db = adminDb();
  const snap = await db.collectionGroup("drafts").where("status", "==", "scheduled").limit(50).get();
  const due = snap.docs.filter((d) => (d.get("scheduledAt") ?? "") <= nowIso).slice(0, 20);

  let sent = 0;
  const errors = [];
  for (const doc of due) {
    const draft = doc.data();
    try {
      const accountSnap = await db.collection("users").doc(draft.userId).collection("accounts").doc(draft.accountId).get();
      if (!accountSnap.exists) throw new Error("Linked mailbox no longer exists");
      const acc = accountSnap.data();
      const response = await fetch(`${proxyBase}/api/send-email`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          smtpConfig: { host: acc.smtpHost, port: acc.smtpPort, user: acc.email, pass: acc.password },
          authType: acc.authType,
          accessToken: acc.accessToken,
          refreshToken: acc.refreshToken,
          mailOptions: {
            from: `"${acc.label || acc.email}" <${acc.email}>`,
            to: draft.to,
            replyTo: draft.replyTo || undefined,
            subject: draft.subject,
            html: draft.body,
          },
        }),
      });
      const data = await response.json().catch(() => ({}));
      if (!data.success) throw new Error(data.error || "Send failed");
      await doc.ref.delete();
      sent += 1;
    } catch (e) {
      // Park failures in the Outbox with the reason instead of retrying blindly.
      try {
        await doc.ref.set(
          { status: "queued", sendError: e.message || "Scheduled send failed", updatedAt: nowIso },
          { merge: true }
        );
      } catch {
        // Draft vanished mid-send; nothing left to update.
      }
      errors.push({ id: doc.id, error: e.message });
    }
  }
  return Response.json({ success: true, checked: snap.size, sent, errors });
};
