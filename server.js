import express from "express";
import { createServer as createViteServer } from "vite";
import path from "path";
import nodemailer from "nodemailer";
import { ImapFlow } from "imapflow";
import { simpleParser } from "mailparser";
import { google } from "googleapis";
import axios from "axios";
import { GoogleGenAI } from "@google/genai";
const GOOGLE_CLIENT_ID = process.env.GOOGLE_CLIENT_ID;
const GOOGLE_CLIENT_SECRET = process.env.GOOGLE_CLIENT_SECRET;
const MICROSOFT_CLIENT_ID = process.env.MICROSOFT_CLIENT_ID;
const MICROSOFT_CLIENT_SECRET = process.env.MICROSOFT_CLIENT_SECRET;
async function startServer() {
    const app = express();
    const PORT = 3000;
    app.use(express.json({ limit: '150mb' }));
    app.use(express.urlencoded({ limit: '150mb', extended: true }));
    // Request size logging
    app.use((req, res, next) => {
        if (req.method === 'POST') {
            const size = parseInt(req.headers['content-length'] || '0');
            if (size > 0) {
                console.log(`[Server] Incoming POST request to ${req.path} - Size: ${(size / (1024 * 1024)).toFixed(2)} MB`);
            }
        }
        next();
    });
    // Android OAuth return path: ?platform=android → state → gnmail:// deep link.
    const ANDROID_OAUTH_STATE = 'gnmail-android';
    const ANDROID_DEEP_LINK = 'gnmail://oauth/callback';
    // Google OAuth Setup
    const getOAuth2Client = () => {
        if (!GOOGLE_CLIENT_ID || !GOOGLE_CLIENT_SECRET) {
            throw new Error("Missing Google OAuth credentials in environment variables");
        }
        return new google.auth.OAuth2(GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, `${process.env.APP_URL || 'http://localhost:3000'}/api/auth/google/callback`);
    };
    // Robust helper to open a mailbox with automatic case/path fuzzy matching
    async function openMailboxWithFallback(client, folder) {
        try {
            const mailbox = await client.mailboxOpen(folder);
            return { mailbox, targetFolder: folder };
        }
        catch (openError) {
            console.warn(`[IMAP] Failed to open folder "${folder}", trying to find a match...`);
            const mailboxes = await client.list();
            // Helper to find a mailbox by fuzzy name
            const findMailbox = (name) => {
                const lowerName = name.toLowerCase();
                return mailboxes.find(m => m.path.toLowerCase() === lowerName ||
                    m.name.toLowerCase() === lowerName ||
                    m.path.toLowerCase().includes(lowerName));
            };
            let match = null;
            const upperFolder = folder.toUpperCase();
            if (upperFolder === 'SENT')
                match = findMailbox('sent');
            else if (upperFolder === 'DRAFTS')
                match = findMailbox('drafts');
            else if (upperFolder === 'TRASH' || upperFolder === 'DELETED')
                match = findMailbox('trash') || findMailbox('deleted');
            else if (upperFolder === 'SPAM' || upperFolder === 'JUNK')
                match = findMailbox('spam') || findMailbox('junk');
            if (match) {
                console.log(`[IMAP] Found matching folder for "${folder}": ${match.path}`);
                const mailbox = await client.mailboxOpen(match.path);
                return { mailbox, targetFolder: match.path };
            }
            else {
                // Fallback to INBOX if nothing found
                console.warn(`[IMAP] No match found for "${folder}", falling back to INBOX`);
                const mailbox = await client.mailboxOpen('INBOX');
                return { mailbox, targetFolder: 'INBOX' };
            }
        }
    }
    // Availability probe for the connect buttons. Booleans only — never secrets.
    // Lets clients hide OAuth options the server isn't configured for
    // (e.g. no Microsoft app registration) instead of failing on click.
    app.get("/api/auth/status", (req, res) => {
        res.json({
            google: Boolean(GOOGLE_CLIENT_ID && GOOGLE_CLIENT_SECRET),
            microsoft: Boolean(MICROSOFT_CLIENT_ID && MICROSOFT_CLIENT_SECRET),
        });
    });
    app.get("/api/auth/google/url", (req, res) => {
        try {
            const oauth2Client = getOAuth2Client();
            const url = oauth2Client.generateAuthUrl({
                access_type: 'offline',
                prompt: 'consent',
                ...(req.query.platform === 'android' ? { state: ANDROID_OAUTH_STATE } : {}),
                scope: [
                    'https://www.googleapis.com/auth/userinfo.email',
                    'https://www.googleapis.com/auth/userinfo.profile',
                    'https://mail.google.com/' // Full access for IMAP/SMTP
                ]
            });
            res.json({ url });
        }
        catch (error) {
            res.status(500).json({ error: error.message });
        }
    });
    app.get("/api/auth/google/callback", async (req, res) => {
        const { code, state } = req.query;
        try {
            const oauth2Client = getOAuth2Client();
            const { tokens } = await oauth2Client.getToken(code);
            // Get user info
            oauth2Client.setCredentials(tokens);
            const oauth2 = google.oauth2({ version: 'v2', auth: oauth2Client });
            const userInfo = await oauth2.userinfo.get();
            if (state === ANDROID_OAUTH_STATE) {
                const payload = encodeURIComponent(JSON.stringify({ tokens, userInfo: userInfo.data }));
                const deepLink = `${ANDROID_DEEP_LINK}?provider=google&payload=${payload}`;
                return res.send(`
        <html>
          <head><meta http-equiv="refresh" content="0;url=${deepLink}"></head>
          <body style="display:flex;align-items:center;justify-content:center;height:100vh;font-family:sans-serif;background:#0f172a;color:white;text-align:center;">
            <div>
              <h2>Authentication successful!</h2>
              <p>Opening the GNmail app…</p>
              <p><a href="${deepLink}" style="color:#60a5fa;">Tap here if the app doesn't open</a></p>
            </div>
            <script>window.location.href = ${JSON.stringify(deepLink)};</script>
          </body>
        </html>
      `);
            }
            // Return a script that sends the tokens back to the opener
            res.send(`
        <html>
          <body>
            <script>
              if (window.opener) {
                window.opener.postMessage({ 
                  type: 'GOOGLE_AUTH_SUCCESS', 
                  tokens: ${JSON.stringify(tokens)},
                  userInfo: ${JSON.stringify(userInfo.data)}
                }, '*');
                window.close();
              } else {
                window.location.href = '/';
              }
            </script>
            <p>Authentication successful. You can close this window.</p>
          </body>
        </html>
      `);
        }
        catch (error) {
            console.error("OAuth Error:", error);
            res.status(500).send("Authentication failed");
        }
    });
    // Microsoft OAuth Setup
    app.get("/api/auth/microsoft/url", (req, res) => {
        try {
            if (!MICROSOFT_CLIENT_ID) {
                throw new Error("Missing MICROSOFT_CLIENT_ID");
            }
            const redirectUri = `${process.env.APP_URL || 'http://localhost:3000'}/api/auth/microsoft/callback`;
            const scopes = [
                'openid',
                'profile',
                'email',
                'offline_access',
                'https://outlook.office.com/IMAP.AccessAsUser.All',
                'https://outlook.office.com/SMTP.Send'
            ].join(' ');
            const state = req.query.platform === 'android' ? `&state=${ANDROID_OAUTH_STATE}` : '';
            const url = `https://login.microsoftonline.com/common/oauth2/v2.0/authorize?client_id=${MICROSOFT_CLIENT_ID}&response_type=code&redirect_uri=${encodeURIComponent(redirectUri)}&response_mode=query&scope=${encodeURIComponent(scopes)}&prompt=consent${state}`;
            res.json({ url });
        }
        catch (error) {
            res.status(500).json({ error: error.message });
        }
    });
    app.get("/api/auth/microsoft/callback", async (req, res) => {
        const { code, state } = req.query;
        try {
            const redirectUri = `${process.env.APP_URL || 'http://localhost:3000'}/api/auth/microsoft/callback`;
            const tokenResponse = await axios.post('https://login.microsoftonline.com/common/oauth2/v2.0/token', new URLSearchParams({
                client_id: MICROSOFT_CLIENT_ID,
                client_secret: MICROSOFT_CLIENT_SECRET,
                code: code,
                redirect_uri: redirectUri,
                grant_type: 'authorization_code',
            }).toString(), { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } });
            const tokens = tokenResponse.data;
            // Get user info from ID token or Graph
            const userInfoResponse = await axios.get('https://graph.microsoft.com/v1.0/me', {
                headers: { Authorization: `Bearer ${tokens.access_token}` }
            });
            const graphUser = userInfoResponse.data;
            const userInfo = {
                email: graphUser.mail || graphUser.userPrincipalName,
                name: graphUser.displayName
            };
            if (state === ANDROID_OAUTH_STATE) {
                const payload = encodeURIComponent(JSON.stringify({ tokens, userInfo }));
                const deepLink = `${ANDROID_DEEP_LINK}?provider=microsoft&payload=${payload}`;
                return res.send(`
        <html>
          <head><meta http-equiv="refresh" content="0;url=${deepLink}"></head>
          <body style="display:flex;align-items:center;justify-content:center;height:100vh;font-family:sans-serif;background:#0f172a;color:white;text-align:center;">
            <div>
              <h2>Authentication successful!</h2>
              <p>Opening the GNmail app…</p>
              <p><a href="${deepLink}" style="color:#60a5fa;">Tap here if the app doesn't open</a></p>
            </div>
            <script>window.location.href = ${JSON.stringify(deepLink)};</script>
          </body>
        </html>
      `);
            }
            res.send(`
        <html>
          <body>
            <script>
              if (window.opener) {
                window.opener.postMessage({ 
                  type: 'MICROSOFT_AUTH_SUCCESS', 
                  tokens: ${JSON.stringify(tokens)},
                  userInfo: ${JSON.stringify(userInfo)}
                }, '*');
                window.close();
              } else {
                window.location.href = '/';
              }
            </script>
            <p>Authentication successful. You can close this window.</p>
          </body>
        </html>
      `);
        }
        catch (error) {
            console.error("Microsoft OAuth Error:", error?.response?.data || error.message);
            res.status(500).send("Authentication failed");
        }
    });
    // API: Send Email (SMTP Proxy)
    app.post("/api/send-email", async (req, res) => {
        const { smtpConfig, mailOptions, authType, accessToken, refreshToken } = req.body;
        if (!smtpConfig || !mailOptions) {
            return res.status(400).json({ error: "Missing configuration or mail options" });
        }
        try {
            const transporterOptions = {
                host: smtpConfig.host,
                port: smtpConfig.port,
                secure: smtpConfig.port === 465,
            };
            if (authType === 'oauth2') {
                let currentAccessToken = accessToken;
                let currentClientId = GOOGLE_CLIENT_ID;
                let currentClientSecret = GOOGLE_CLIENT_SECRET;
                // Determine if it's Google or Microsoft based on host or a flag
                const isMicrosoft = smtpConfig.host.includes('office365') || smtpConfig.host.includes('outlook');
                if (isMicrosoft) {
                    currentClientId = MICROSOFT_CLIENT_ID;
                    currentClientSecret = MICROSOFT_CLIENT_SECRET;
                    // Refresh Microsoft token if needed
                    if (refreshToken) {
                        try {
                            const refreshResponse = await axios.post('https://login.microsoftonline.com/common/oauth2/v2.0/token', new URLSearchParams({
                                client_id: MICROSOFT_CLIENT_ID,
                                client_secret: MICROSOFT_CLIENT_SECRET,
                                refresh_token: refreshToken,
                                grant_type: 'refresh_token',
                            }).toString(), { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } });
                            currentAccessToken = refreshResponse.data.access_token;
                        }
                        catch (err) {
                            console.error("Failed to refresh Microsoft token for SMTP:", err);
                        }
                    }
                }
                transporterOptions.auth = {
                    type: 'OAuth2',
                    user: smtpConfig.user,
                    clientId: currentClientId,
                    clientSecret: currentClientSecret,
                    refreshToken: refreshToken,
                    accessToken: currentAccessToken
                };
            }
            else {
                transporterOptions.auth = {
                    user: smtpConfig.user,
                    pass: smtpConfig.pass,
                };
            }
            const transporter = nodemailer.createTransport(transporterOptions);
            const info = await transporter.sendMail(mailOptions);
            res.json({ success: true, messageId: info.messageId });
        }
        catch (error) {
            console.error("SMTP Error:", error);
            let errorMessage = error.message;
            if (errorMessage.includes("552-5.7.0") || errorMessage.includes("security issue")) {
                errorMessage = "The email was blocked by the provider (e.g. Gmail) because the attachment contains a potential security risk. This often happens with ZIP files containing scripts (.js), executables (.exe), or other restricted file types. Try removing those files or sharing via a cloud link (Google Drive/Dropbox).";
            }
            else if (errorMessage.toLowerCase().includes("invalid_grant") || errorMessage.toLowerCase().includes("expired") || errorMessage.toLowerCase().includes("revoked")) {
                errorMessage = "Your email connection has expired or been revoked. Please go to Settings, remove this account, and connect it again to refresh the access.";
            }
            res.status(500).json({ error: errorMessage });
        }
    });
    // API: Fetch Emails (IMAP Proxy)
    app.post("/api/fetch-emails", async (req, res) => {
        const { imapConfig, folder = "INBOX", limit = 20, authType, accessToken, refreshToken } = req.body;
        if (!imapConfig) {
            return res.status(400).json({ error: "Missing IMAP configuration" });
        }
        const imapOptions = {
            host: imapConfig.host,
            port: imapConfig.port,
            secure: imapConfig.port === 993,
            logger: false,
        };
        if (authType === 'oauth2') {
            let currentAccessToken = accessToken;
            const isMicrosoft = imapConfig.host.includes('office365') || imapConfig.host.includes('outlook');
            if (isMicrosoft) {
                // Refresh Microsoft token
                if (refreshToken) {
                    try {
                        const refreshResponse = await axios.post('https://login.microsoftonline.com/common/oauth2/v2.0/token', new URLSearchParams({
                            client_id: MICROSOFT_CLIENT_ID,
                            client_secret: MICROSOFT_CLIENT_SECRET,
                            refresh_token: refreshToken,
                            grant_type: 'refresh_token',
                        }).toString(), { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } });
                        currentAccessToken = refreshResponse.data.access_token;
                    }
                    catch (err) {
                        console.error("Failed to refresh Microsoft token for IMAP:", err);
                    }
                }
            }
            else {
                // Refresh Google token
                if (refreshToken) {
                    try {
                        const client = new google.auth.OAuth2(GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET);
                        client.setCredentials({ refresh_token: refreshToken });
                        const { token } = await client.getAccessToken();
                        if (token)
                            currentAccessToken = token;
                    }
                    catch (err) {
                        console.error("Failed to refresh token for IMAP:", err);
                    }
                }
            }
            imapOptions.auth = {
                user: imapConfig.user,
                accessToken: currentAccessToken
            };
        }
        else {
            imapOptions.auth = {
                user: imapConfig.user,
                pass: imapConfig.pass,
            };
        }
        const client = new ImapFlow(imapOptions);
        try {
            await client.connect();
            const { mailbox, targetFolder } = await openMailboxWithFallback(client, folder);
            let lock;
            try {
                lock = await client.getMailboxLock(targetFolder);
            }
            catch (lockError) {
                console.warn("[IMAP] Failed to get mailbox lock, continuing without lock:", lockError);
            }
            const messages = [];
            try {
                // Fetch last 'limit' messages using sequence range
                // Note: Avoiding STATUS on the currently selected mailbox as per IMAP RFC 3501 Section 6.4.4 ("The STATUS command MUST NOT be used on the currently selected mailbox")
                // Instead, grab the count directly from the opened mailbox object
                const totalMessages = mailbox ? (mailbox.exists || 0) : 0;
                if (totalMessages > 0) {
                    const start = Math.max(1, totalMessages - limit + 1);
                    // Explicit range start:end is significantly safer and is supported by 100% of servers
                    const range = `${start}:${totalMessages}`;
                    try {
                        // ONLY fetch envelope and flags for the list view - MUCH FASTER
                        for await (const msg of client.fetch(range, { envelope: true, flags: true })) {
                            messages.push({
                                uid: msg.uid,
                                seq: msg.seq,
                                subject: msg.envelope.subject || "(No Subject)",
                                from: msg.envelope.from?.map(f => f.name ? `${f.name} <${f.address}>` : f.address).join(", ") || "(Unknown Sender)",
                                to: msg.envelope.to?.map(t => t.address).join(", "),
                                date: msg.envelope.date || new Date().toISOString(),
                                snippet: "", // Snippet will be empty until body is fetched
                                body: "", // Body will be fetched on demand
                                isRead: msg.flags ? msg.flags.has("\\Seen") : false,
                                attachments: [] // Attachments will be fetched on demand
                            });
                        }
                    }
                    catch (fetchError) {
                        console.error("[IMAP] Fetch command failed:", fetchError);
                        throw new Error(`IMAP Fetch failed: ${fetchError.message} (Command: ${fetchError.command || 'FETCH'}${fetchError.response ? `, Response: ${fetchError.response}` : ''})`);
                    }
                }
            }
            finally {
                if (lock) {
                    lock.release();
                }
            }
            await client.logout();
            res.json({ success: true, messages: messages.reverse() });
        }
        catch (error) {
            console.error("IMAP Error:", error);
            let errorDetails = error.message;
            if (error.command) {
                errorDetails += ` (Command: ${error.command}`;
                if (error.response) {
                    errorDetails += `, Response: ${error.response}`;
                }
                errorDetails += `)`;
            }
            else if (error.response) {
                errorDetails += ` (Response: ${error.response})`;
            }
            res.status(500).json({ error: `IMAP Error: ${errorDetails}` });
        }
    });
    // API: List Mail Folders (IMAP LIST Proxy)
    // Powers the Gmail-style folder navigation on web and Android: clients
    // classify special-use mailboxes into the standard folders (inbox, sent,
    // drafts, trash, spam) and show everything else under "More".
    app.post("/api/list-folders", async (req, res) => {
        const { imapConfig, authType, accessToken, refreshToken } = req.body;
        if (!imapConfig) {
            return res.status(400).json({ error: "Missing IMAP configuration" });
        }
        const imapOptions = {
            host: imapConfig.host,
            port: imapConfig.port,
            secure: imapConfig.port === 993,
            logger: false,
        };
        if (authType === 'oauth2') {
            let currentAccessToken = accessToken;
            const isMicrosoft = imapConfig.host.includes('office365') || imapConfig.host.includes('outlook');
            if (isMicrosoft) {
                // Refresh Microsoft token
                if (refreshToken) {
                    try {
                        const refreshResponse = await axios.post('https://login.microsoftonline.com/common/oauth2/v2.0/token', new URLSearchParams({
                            client_id: MICROSOFT_CLIENT_ID,
                            client_secret: MICROSOFT_CLIENT_SECRET,
                            refresh_token: refreshToken,
                            grant_type: 'refresh_token',
                        }).toString(), { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } });
                        currentAccessToken = refreshResponse.data.access_token;
                    }
                    catch (err) {
                        console.error("Failed to refresh Microsoft token for IMAP:", err);
                    }
                }
            }
            else {
                // Refresh Google token
                if (refreshToken) {
                    try {
                        const client = new google.auth.OAuth2(GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET);
                        client.setCredentials({ refresh_token: refreshToken });
                        const { token } = await client.getAccessToken();
                        if (token)
                            currentAccessToken = token;
                    }
                    catch (err) {
                        console.error("Failed to refresh token for IMAP:", err);
                    }
                }
            }
            imapOptions.auth = {
                user: imapConfig.user,
                accessToken: currentAccessToken
            };
        }
        else {
            imapOptions.auth = {
                user: imapConfig.user,
                pass: imapConfig.pass,
            };
        }
        const client = new ImapFlow(imapOptions);
        try {
            await client.connect();
            const mailboxes = await client.list();
            await client.logout();
            // Skip \Noselect containers (e.g. Gmail's "[Gmail]" parent) — they
            // cannot be opened, so clients must not offer them as folders.
            const folders = mailboxes
                .filter((mb) => !mb.flags.has("\\Noselect"))
                .map((mb) => ({
                path: mb.path,
                name: mb.name,
                delimiter: mb.delimiter,
                specialUse: mb.specialUse ?? null,
                flags: [...mb.flags],
            }));
            res.json({ success: true, folders });
        }
        catch (error) {
            console.error("IMAP Error:", error);
            res.status(500).json({ error: `IMAP Error: ${error.message}` });
        }
    });
    const handleImapError = (error) => {
        let msg = error.message;
        if (msg.toLowerCase().includes("invalid_grant") || msg.toLowerCase().includes("auth") || msg.toLowerCase().includes("expired") || msg.toLowerCase().includes("revoked")) {
            return "Your connection has expired. Please remove and re-add this account in Settings.";
        }
        return `IMAP Error: ${msg}`;
    };
    // API: Fetch Single Message Body (IMAP Proxy)
    app.post("/api/fetch-message-body", async (req, res) => {
        const { imapConfig, uid, folder = "INBOX", authType, accessToken, refreshToken } = req.body;
        if (!imapConfig || !uid) {
            return res.status(400).json({ error: "Missing configuration or UID" });
        }
        const imapOptions = {
            host: imapConfig.host,
            port: imapConfig.port,
            secure: imapConfig.port === 993,
            logger: false,
        };
        if (authType === 'oauth2') {
            let currentAccessToken = accessToken;
            const isMicrosoft = imapConfig.host.includes('office365') || imapConfig.host.includes('outlook');
            if (isMicrosoft && refreshToken) {
                try {
                    const refreshResponse = await axios.post('https://login.microsoftonline.com/common/oauth2/v2.0/token', new URLSearchParams({
                        client_id: MICROSOFT_CLIENT_ID,
                        client_secret: MICROSOFT_CLIENT_SECRET,
                        refresh_token: refreshToken,
                        grant_type: 'refresh_token',
                    }).toString(), { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } });
                    currentAccessToken = refreshResponse.data.access_token;
                }
                catch (err) {
                    console.error("Failed to refresh Microsoft token for Body Fetch:", err);
                }
            }
            else if (!isMicrosoft && refreshToken) {
                try {
                    const client = new google.auth.OAuth2(GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET);
                    client.setCredentials({ refresh_token: refreshToken });
                    const { token } = await client.getAccessToken();
                    if (token)
                        currentAccessToken = token;
                }
                catch (err) {
                    console.error("Failed to refresh Google token for Body Fetch:", err);
                }
            }
            imapOptions.auth = { user: imapConfig.user, accessToken: currentAccessToken };
        }
        else {
            imapOptions.auth = { user: imapConfig.user, pass: imapConfig.pass };
        }
        const client = new ImapFlow(imapOptions);
        try {
            await client.connect();
            console.log(`[IMAP] Connected for body fetch. User: ${imapConfig.user}, Folder: ${folder}, UID: ${uid}`);
            const { targetFolder } = await openMailboxWithFallback(client, folder);
            const lock = await client.getMailboxLock(targetFolder);
            let messageData = null;
            try {
                // Ensure UID is a string and valid
                const uidStr = uid.toString();
                const msg = await client.fetchOne(uidStr, { source: true }, { uid: true });
                if (msg && msg.source) {
                    const parsed = await simpleParser(msg.source);
                    // List-Unsubscribe header powers the one-click unsubscribe button.
                    let listUnsubscribe = null;
                    try {
                        const raw = parsed.headers.get("list-unsubscribe");
                        if (raw) {
                            const parts = String(raw).split(",").map((s) => s.trim().replace(/^<|>$/g, ""));
                            const url = parts.find((p) => /^https?:\/\//i.test(p)) || null;
                            const mailto = parts.find((p) => /^mailto:/i.test(p)) || null;
                            if (url || mailto)
                                listUnsubscribe = { url, mailto };
                        }
                    }
                    catch { /* malformed header — no unsubscribe button */ }
                    messageData = {
                        snippet: parsed.text?.substring(0, 100) || "",
                        body: parsed.html || parsed.textAsHtml || parsed.text || "",
                        unsubscribe: listUnsubscribe,
                        attachments: parsed.attachments.map(att => ({
                            filename: att.filename || "unnamed-attachment",
                            contentType: att.contentType,
                            size: att.size,
                            contentId: att.contentId,
                            url: `data:${att.contentType};base64,${att.content.toString('base64')}`
                        }))
                    };
                }
                else {
                    console.warn(`[IMAP] Message UID ${uidStr} not found in folder ${targetFolder}`);
                }
            }
            catch (fetchError) {
                console.error(`[IMAP] fetchOne failed for UID ${uid}:`, fetchError.message);
                throw fetchError;
            }
            finally {
                lock.release();
            }
            await client.logout();
            if (messageData) {
                res.json({ success: true, ...messageData });
            }
            else {
                res.status(404).json({ error: "Message not found" });
            }
        }
        catch (error) {
            console.error("IMAP Body Fetch Error:", error.message);
            res.status(500).json({ error: error.message });
        }
    });
    // API: Update Email Flags (Mark as Read/Unread)
    app.post("/api/update-flags", async (req, res) => {
        const { imapConfig, uid, flags, action, folder = "INBOX", authType, accessToken, refreshToken } = req.body;
        if (!imapConfig || !uid || !flags || !action) {
            return res.status(400).json({ error: "Missing required parameters" });
        }
        const imapOptions = {
            host: imapConfig.host,
            port: imapConfig.port,
            secure: imapConfig.port === 993,
            logger: false,
        };
        if (authType === 'oauth2') {
            let currentAccessToken = accessToken;
            const isMicrosoft = imapConfig.host.includes('office365') || imapConfig.host.includes('outlook');
            if (isMicrosoft) {
                if (refreshToken) {
                    try {
                        const refreshResponse = await axios.post('https://login.microsoftonline.com/common/oauth2/v2.0/token', new URLSearchParams({
                            client_id: MICROSOFT_CLIENT_ID,
                            client_secret: MICROSOFT_CLIENT_SECRET,
                            refresh_token: refreshToken,
                            grant_type: 'refresh_token',
                        }).toString(), { headers: { 'Content-Type': 'application/x-www-form-urlencoded' } });
                        currentAccessToken = refreshResponse.data.access_token;
                    }
                    catch (err) {
                        console.error("Failed to refresh Microsoft token for IMAP Flag Update:", err);
                    }
                }
            }
            else {
                if (refreshToken) {
                    try {
                        const client = new google.auth.OAuth2(GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET);
                        client.setCredentials({ refresh_token: refreshToken });
                        const { token } = await client.getAccessToken();
                        if (token)
                            currentAccessToken = token;
                    }
                    catch (err) {
                        console.error("Failed to refresh token for IMAP Flag Update:", err);
                    }
                }
            }
            imapOptions.auth = { user: imapConfig.user, accessToken: currentAccessToken };
        }
        else {
            imapOptions.auth = { user: imapConfig.user, pass: imapConfig.pass };
        }
        const client = new ImapFlow(imapOptions);
        try {
            await client.connect();
            const { targetFolder } = await openMailboxWithFallback(client, folder);
            const lock = await client.getMailboxLock(targetFolder);
            try {
                if (action === 'add') {
                    await client.messageFlagsAdd({ uid }, flags);
                }
                else if (action === 'remove') {
                    await client.messageFlagsRemove({ uid }, flags);
                }
                else if (action === 'set') {
                    await client.messageFlagsSet({ uid }, flags);
                }
                res.json({ success: true });
            }
            finally {
                lock.release();
            }
            await client.logout();
        }
        catch (error) {
            console.error("IMAP Flag Error:", error);
            res.status(500).json({ error: error.message });
        }
    });
    const geminiDelay = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
    async function geminiWithRetry(fn, retries = 3, delayMs = 1000) {
        try {
            return await fn();
        }
        catch (error) {
            const msg = error?.message ?? "";
            const retryable = msg.includes("429") || msg.includes("RESOURCE_EXHAUSTED") || msg.includes("503") || msg.includes("UNAVAILABLE");
            if (retries > 0 && retryable) {
                await geminiDelay(delayMs);
                return geminiWithRetry(fn, retries - 1, delayMs * 2);
            }
            throw error;
        }
    }
    // Meta Muse via the Model API (POST api.meta.ai/v1/messages).
    // Standard mode only: Contributor models may train on request data,
    // which is unacceptable for mailbox content.
    const MUSE_API_URL = "https://api.meta.ai/v1/messages";
    const MUSE_MODEL = process.env.MUSE_MODEL || "muse-spark-1.3";
    async function callMuse(prompt, retries = 3, delayMs = 1000) {
        try {
            const response = await fetch(MUSE_API_URL, {
                method: "POST",
                headers: {
                    "Content-Type": "application/json",
                    Authorization: `Bearer ${process.env.MODEL_API_KEY}`,
                },
                body: JSON.stringify({
                    model: MUSE_MODEL,
                    max_tokens: 1024,
                    messages: [{ role: "user", content: prompt }],
                }),
            });
            if (response.status === 429 || response.status === 503 || response.status === 529) {
                throw Object.assign(new Error(`muse:${response.status}`), { retryable: true });
            }
            if (!response.ok) {
                const detail = await response.text().catch(() => "");
                throw new Error(`Muse error ${response.status}: ${detail.slice(0, 200)}`);
            }
            const data = await response.json();
            return (data.content ?? []).filter((b) => b.type === "text").map((b) => b.text).join("");
        }
        catch (error) {
            if (retries > 0 && (error.retryable || error instanceof TypeError)) {
                await geminiDelay(delayMs);
                return callMuse(prompt, retries - 1, delayMs * 2);
            }
            throw error;
        }
    }
    // API: AI Assist — Meta Muse first, Gemini fallback. Keys never leave the server.
    app.post("/api/ai/assist", async (req, res) => {
        const clean = (v) => String(v ?? "").slice(0, 12000);
        const { task } = req.body ?? {};
        const subject = clean(req.body?.subject);
        const body = clean(req.body?.body);
        const instruction = clean(req.body?.instruction);
        const tasks = {
            summarize: { prompt: `Please provide a concise 2-3 sentence summary of the following email.\nSubject: ${subject}\nBody: ${body}` },
            replies: { prompt: `Generate 3 short, context-aware reply suggestions for this email. Return ONLY valid JSON in this shape: {"replies": ["...", "...", "..."]}.\nSubject: ${subject}\nBody: ${body}`, json: true },
            priority: { prompt: `Analyze the priority of this email. Return only one word: "urgent", "normal", or "low".\nSubject: ${subject}\nBody: ${body}` },
            deliverability: { prompt: `Analyze the following email for deliverability and spam risk. Provide a score 0-100 and suggestions.\nSubject: ${subject}\nBody (HTML): ${body}\nReturn ONLY valid JSON: {"score": number, "riskLevel": "Low" | "Medium" | "High", "suggestions": string[], "spammyWordsFound": string[]}`, json: true },
            write: { prompt: `Write a complete, professional email body from these notes. Return ONLY the email body as plain paragraphs (no subject line, no quotation marks, no preamble).\nSubject: ${subject}\nNotes: ${instruction || body}` },
            rephrase: { prompt: `Rewrite the following email body to sound ${instruction || "more professional and polished"}. Keep the same meaning and facts. Return ONLY the rewritten body as plain paragraphs.\n\n${body}` },
            shorten: { prompt: `Shorten the following email to its essentials without losing key facts or requests. Return ONLY the shortened body as plain paragraphs.\n\n${body}` },
            expand: { prompt: `Expand the following rough notes into a complete, polite email body. Return ONLY the email body as plain paragraphs.\n\n${instruction || body}` },
        };
        const spec = tasks[task];
        if (!spec) {
            return res.status(400).json({ error: "Unknown AI task" });
        }
        const useMuse = Boolean(process.env.MODEL_API_KEY);
        if (!useMuse && !process.env.GEMINI_API_KEY) {
            return res.status(501).json({ error: "AI is not configured on this server." });
        }
        try {
            let text;
            if (useMuse) {
                text = await callMuse(spec.prompt);
            }
            else {
                const ai = new GoogleGenAI({ apiKey: process.env.GEMINI_API_KEY });
                text = await geminiWithRetry(async () => {
                    const response = await ai.models.generateContent({
                        model: "gemini-3-flash-preview",
                        contents: spec.prompt,
                        ...(spec.json ? { config: { responseMimeType: "application/json" } } : {}),
                    });
                    return response.text;
                });
            }
            res.json({ success: true, text: text || "" });
        }
        catch (error) {
            console.error("AI assist error:", error?.message || error);
            res.status(502).json({ error: "The AI service is unavailable right now. Try again in a moment." });
        }
    });
    // API: Test Connection
    app.post("/api/test-connection", async (req, res) => {
        const { config, type } = req.body; // type: 'smtp' or 'imap'
        try {
            if (type === "smtp") {
                const transporter = nodemailer.createTransport({
                    host: config.host,
                    port: config.port,
                    secure: config.port === 465,
                    auth: { user: config.user, pass: config.pass },
                });
                await transporter.verify();
                res.json({ success: true });
            }
            else {
                const client = new ImapFlow({
                    host: config.host,
                    port: config.port,
                    secure: config.port === 993,
                    auth: { user: config.user, pass: config.pass },
                    logger: false,
                });
                await client.connect();
                await client.logout();
                res.json({ success: true });
            }
        }
        catch (error) {
            res.status(500).json({ error: error.message });
        }
    });
    // Vite middleware for development
    if (process.env.NODE_ENV !== "production") {
        const vite = await createViteServer({
            server: { middlewareMode: true },
            appType: "spa",
        });
        app.use(vite.middlewares);
    }
    else {
        const distPath = path.join(process.cwd(), "dist");
        app.use(express.static(distPath));
        app.get("*", (req, res) => {
            res.sendFile(path.join(distPath, "index.html"));
        });
    }
    app.listen(PORT, "0.0.0.0", () => {
        console.log(`Server running on http://localhost:${PORT}`);
    });
}
startServer();
