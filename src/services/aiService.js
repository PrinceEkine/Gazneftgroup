import { apiFetch } from "../lib/apiBase";

/**
 * AI assist, server-only.
 *
 * The backend holds the provider key and calls Meta Muse (Standard mode,
 * no training) — see backend AiService. There is deliberately NO browser-side
 * fallback: a fallback would ship an API key in the public bundle and send
 * mail to a provider the privacy policy doesn't name. If the server can't do
 * AI, the feature says so.
 *
 * Every function here is called only from an explicit user action.
 */
async function serverAssist(task, payload) {
    const data = await apiFetch('/api/ai/assist', { body: { task, ...payload } });
    return data.text;
}

export async function summarizeEmail(subject, body) {
    try {
        return (await serverAssist('summarize', { subject, body })) || "Could not generate summary.";
    }
    catch (error) {
        console.error("Summarization failed:", error);
        return error?.status === 501 ? "AI isn't available on this server." : "Could not generate summary.";
    }
}

export async function detectPriority(subject, body) {
    try {
        const result = (await serverAssist('priority', { subject, body }))?.toLowerCase().trim() ?? '';
        if (result.includes('urgent'))
            return 'urgent';
        if (result.includes('low'))
            return 'low';
        return 'normal';
    }
    catch (error) {
        console.error("Priority detection failed:", error);
        return 'normal';
    }
}

export async function generateSmartReplies(subject, body) {
    try {
        const result = await serverAssist('replies', { subject, body });
        return JSON.parse(result || '{"replies": []}').replies ?? [];
    }
    catch (error) {
        console.error("Smart replies failed:", error);
        return [];
    }
}

export async function checkDeliverability(subject, body) {
    const result = await serverAssist('deliverability', { subject, body });
    return JSON.parse(result || '{"score": 0, "riskLevel": "High", "suggestions": [], "spammyWordsFound": []}');
}

/** Compose assistant: write / rephrase / shorten / expand. Returns plain text. */
export async function assistEmail(task, { subject = "", body = "", instruction = "" } = {}) {
    return serverAssist(task, { subject, body, instruction });
}
