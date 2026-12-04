import { GoogleGenAI, Type } from "@google/genai";
import { apiUrl } from "../lib/apiBase";

// Server-first AI: the proxy calls Meta Muse (Standard mode) and holds the key.
// Direct Gemini fallback keeps AI working in local dev when the proxy has
// neither MODEL_API_KEY nor GEMINI_API_KEY configured.
async function serverAssist(task, payload) {
    const response = await fetch(apiUrl('/api/ai/assist'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ task, ...payload }),
    });
    if (!response.ok)
        throw new Error(`server-ai:${response.status}`);
    const data = await response.json();
    if (!data.success)
        throw new Error(data.error || 'server-ai');
    return data.text;
}

const directAi = new GoogleGenAI({ apiKey: process.env.GEMINI_API_KEY || "" });
const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));
async function directRetry(fn, retries = 3, initialDelay = 1000) {
    try {
        return await fn();
    }
    catch (error) {
        const msg = error?.message ?? "";
        const retryable = msg.includes('429') || msg.includes('RESOURCE_EXHAUSTED');
        if (retries > 0 && retryable) {
            await delay(initialDelay);
            return directRetry(fn, retries - 1, initialDelay * 2);
        }
        throw error;
    }
}
async function directGenerate(prompt, json = false) {
    return directRetry(async () => {
        const response = await directAi.models.generateContent({
            model: "gemini-3-flash-preview",
            contents: prompt,
            ...(json ? { config: { responseMimeType: "application/json" } } : {}),
        });
        return response.text;
    });
}

export async function summarizeEmail(subject, body) {
    try {
        return (await serverAssist('summarize', { subject, body })) || "Could not generate summary.";
    }
    catch {
        try {
            const result = await directGenerate(`Please provide a concise 2-3 sentence summary of the following email.\nSubject: ${subject}\nBody: ${body}`);
            return result || "Could not generate summary.";
        }
        catch (error) {
            console.error("Summarization failed:", error);
            return "Could not generate summary.";
        }
    }
}
export async function detectPriority(subject, body) {
    const classify = (result) => {
        if (result?.includes('urgent'))
            return 'urgent';
        if (result?.includes('low'))
            return 'low';
        return 'normal';
    };
    try {
        return classify((await serverAssist('priority', { subject, body }))?.toLowerCase().trim());
    }
    catch {
        try {
            const result = await directGenerate(`Analyze the priority of this email. Return only one word: "urgent", "normal", or "low".\nSubject: ${subject}\nBody: ${body}`);
            return classify(result?.toLowerCase().trim());
        }
        catch (error) {
            console.error("Priority detection failed:", error);
            return 'normal';
        }
    }
}
export async function generateSmartReplies(subject, body) {
    const parse = (result) => {
        try {
            return JSON.parse(result || '{"replies": []}').replies ?? [];
        }
        catch {
            return [];
        }
    };
    try {
        return parse(await serverAssist('replies', { subject, body }));
    }
    catch {
        try {
            const result = await directRetry(async () => {
                const response = await directAi.models.generateContent({
                    model: "gemini-3-flash-preview",
                    contents: `Generate 3 short, context-aware reply suggestions for this email.\nSubject: ${subject}\nBody: ${body}`,
                    config: {
                        responseMimeType: "application/json",
                        responseSchema: {
                            type: Type.OBJECT,
                            properties: { replies: { type: Type.ARRAY, items: { type: Type.STRING } } },
                            required: ["replies"],
                        },
                    },
                });
                return response.text;
            });
            return parse(result);
        }
        catch (error) {
            console.error("Smart replies failed:", error);
            return [];
        }
    }
}
export async function checkDeliverability(subject, body) {
    const parse = (result) => JSON.parse(result || '{"score": 0, "riskLevel": "High", "suggestions": [], "spammyWordsFound": []}');
    try {
        return parse(await serverAssist('deliverability', { subject, body }));
    }
    catch {
        const prompt = `Analyze the following email for deliverability and spam risk. Provide a score from 0 to 100 and specific suggestions.\nSubject: ${subject}\nBody (HTML): ${body}\nReturn ONLY valid JSON: {"score": number, "riskLevel": "Low" | "Medium" | "High", "suggestions": string[], "spammyWordsFound": string[]}`;
        const result = await directGenerate(prompt, true);
        if (!result)
            throw new Error("No response from AI");
        return parse(result);
    }
}
/** Compose assistant: write / rephrase / shorten / expand. Returns plain text. */
export async function assistEmail(task, { subject = "", body = "", instruction = "" } = {}) {
    try {
        return await serverAssist(task, { subject, body, instruction });
    }
    catch {
        const prompts = {
            write: `Write a complete, professional email body from these notes. Return ONLY the email body as plain paragraphs (no subject line, no quotation marks, no preamble).\nSubject: ${subject}\nNotes: ${instruction || body}`,
            rephrase: `Rewrite the following email body to sound ${instruction || "more professional and polished"}. Keep the same meaning and facts. Return ONLY the rewritten body as plain paragraphs.\n\n${body}`,
            shorten: `Shorten the following email to its essentials without losing key facts or requests. Return ONLY the shortened body as plain paragraphs.\n\n${body}`,
            expand: `Expand the following rough notes into a complete, polite email body. Return ONLY the email body as plain paragraphs.\n\n${instruction || body}`,
        };
        if (!prompts[task])
            throw new Error("Unknown AI task");
        return directGenerate(prompts[task]);
    }
}
