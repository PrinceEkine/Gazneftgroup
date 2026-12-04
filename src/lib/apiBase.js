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
