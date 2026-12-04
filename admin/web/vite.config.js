import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      // Local dev: forward API calls to the Kotlin backend (:8080), which
      // serves the admin route trees (/api/users|metrics|provision).
      "/api": "http://localhost:8080",
    },
  },
});
