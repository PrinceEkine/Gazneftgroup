import { auth } from './firebase';

/**
 * Base URL of the Kotlin backend (./backend, Spring Boot).
 *
 * Empty = same origin: local `vite dev` proxies /api to localhost:8080
 * (see vite.config.js), so nothing needs configuring on your machine.
 *
 * In production the frontend (static hosting) and the backend (jar host)
 * live on different origins, so set VITE_API_BASE_URL to the backend's
 * public URL, e.g. https://api.gnmail.app (no trailing slash).
 */
export const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? "").replace(/\/$/, "");

export function apiUrl(path) {
    return `${API_BASE}${path}`;
}

/**
 * Origin the backend's OAuth popup posts its result from. Same as ours in
 * local dev (vite proxy); the backend's own origin in production.
 */
export const API_ORIGIN = API_BASE ? new URL(API_BASE).origin : window.location.origin;

/**
 * Authenticated call to the backend. Every mail/AI route requires the
 * signed-in user's Firebase ID token; mailbox secrets never travel from the
 * browser — callers pass an `accountId` and the server does the rest.
 *
 * Resolves to the parsed JSON body. Rejects with an Error whose message is
 * the server's `error` field (or a generic one), and `status` set.
 */
export async function apiFetch(path, { method = 'POST', body, signal } = {}) {
    const user = auth.currentUser;
    if (!user)
        throw Object.assign(new Error('You are signed out. Sign in again.'), { status: 401 });
    const token = await user.getIdToken();
    const response = await fetch(apiUrl(path), {
        method,
        signal,
        headers: {
            Authorization: `Bearer ${token}`,
            ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
        },
        body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    const contentType = response.headers.get('content-type') || '';
    if (!contentType.includes('application/json')) {
        const hint = response.status === 413
            ? 'File too large. Share larger files via a link.'
            : `Server error (${response.status}). Ensure the backend is running.`;
        throw Object.assign(new Error(hint), { status: response.status });
    }
    const data = await response.json();
    if (!response.ok || data.success === false) {
        throw Object.assign(new Error(data.error || `Request failed (${response.status})`), { status: response.status });
    }
    return data;
}
