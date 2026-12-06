import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import path from 'path';
import { defineConfig } from 'vite';
// No `define` of server secrets: anything defined here is pasted into the
// public JavaScript bundle. AI keys live only on the backend.
export default defineConfig(() => {
    return {
        plugins: [react(), tailwindcss()],
        resolve: {
            alias: {
                '@': path.resolve(import.meta.dirname, '.'),
            },
        },
        server: {
            // HMR is disabled in AI Studio via DISABLE_HMR env var.
            hmr: process.env.DISABLE_HMR !== 'true',
            proxy: {
                // Local dev: the Kotlin backend (./backend) serves /api on :8080.
                '/api': 'http://localhost:8080',
            },
        },
    };
});
