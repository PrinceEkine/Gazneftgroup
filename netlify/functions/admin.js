import serverless from "serverless-http";
import { app } from "../../admin/api/src/index.js";

// Admin API as a Netlify Function on the SAME site as the main app.
// Site redirect /admin-api/* funnels here; index.js strips the prefix so the
// dashboard can call https://<site>/admin-api/api/... with its /api/* paths.
export const handler = serverless(app);
