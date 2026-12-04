# GNmail — Team Guide (read this before the presentation)

GNmail is one mailbox app on two screens: a **website** and an **Android app**.
Both show the same mail, the same accounts, and the same folders, because both
talk to the same two backends: **Firebase** (who you are, which accounts you
linked) and the **mail proxy** (the bit that actually talks to Gmail,
Outlook, Yahoo, iCloud, …).

```
  Website (React) ──┐
                    ├──▶ Firebase (login + linked accounts) ─▶ Mail proxy ─▶ Gmail / Outlook / …
  Android app ──────┘         (Node/Express on Netlify)
```

If you only remember one sentence: **link a mailbox once, on either client,
and it appears on both.**

---

## 1. What the user can do (feature tour)

### Sign up / sign in
- Email + password, or one tap with Google.
- The website and the app share the same login (Firebase Auth).

### Link mailboxes (up to 20)
In the app: open the drawer → **Add account**. On the website: **Settings →
Manage accounts**.

| Provider | How it connects | What the user needs |
|---|---|---|
| Gmail | One-tap Google sign-in, or app password | Nothing / a Google App Password |
| Outlook, Hotmail, Microsoft 365 | One-tap Microsoft sign-in, or app password | Nothing / a Microsoft App Password |
| Yahoo | App password | A Yahoo App Password |
| iCloud (@icloud/@me/@mac) | App password | An Apple App-Specific Password |
| Anything else (Zoho, GMX, company mail…) | Manual IMAP/SMTP form | Host names + ports from the provider |

**Why "app password" and not the normal password?** Every big provider now
blocks normal passwords inside third-party mail apps. An app password is a
special password the user creates once on the provider's site (always under
Security settings) and pastes into GNmail. It only ever goes to that
provider's own servers.

**Why does Google disconnect after 7 days?** Our Google integration is still
in Google's "Testing" mode, which revokes access weekly. Fix: re-add the
account, or move the Google Cloud project to "Production" (one click, then a
Google verification review).

### Read mail
- Folders: **Inbox, Outbox, Sent, Drafts, Snoozed**, plus **Trash, Spam** and
  every custom folder from the account, all under "All labels".
- **Search** the open folder (subject, sender, recipients) — instant, works
  offline.
- Unread counts ("3 new"), pull-to-refresh, offline reading (mail is cached
  on the phone / in the browser session).

### Snooze
Open a message → clock icon → Later today / Tomorrow / This weekend / Next
week. It hides from the Inbox and comes back automatically. The Snoozed
folder lists everything waiting.

### Write mail
- **Compose** with To, Subject, Reply-To and formatting (website) / clean
  mobile editor (app).
- **Attachments** on the website (30 MB cap, dangerous file types blocked
  with a warning).
- **Templates**: save a subject + body once, reuse from the template picker.
- **Outbox**: if sending fails (usually no connection), the message waits in
  the Outbox with the error shown, and can be retried with one tap. Nothing
  is ever silently lost.
- **Reply-To**: answers can go to a different address than the sender.

### AI help (website today, app next)
- **Summarize** any long email in 2–3 sentences.
- **Smart replies**: three one-tap suggested answers.
- **Priority flags**: urgent / normal / low on the newest mail.
- **Deliverability check** while composing: a 0–100 spam-risk score with
  concrete fixes ("remove the word FREE", …).
- All powered by Google Gemini. (On the app, the same features are Phase 2 —
  see §5.)

### Deliverability guide (both clients)
Settings → Deliverability guide: a plain-English manual for landing in the
inbox — SPF/DKIM/DMARC, content rules, IP warm-up, list hygiene.

### Draft sharing (website)
Share a draft with a teammate through a short **PIN**: the draft is
encrypted on your device, the teammate enters the PIN on theirs, and only
they can read it. The server never sees the content.

---

## 2. How to demo it (5-minute script)

1. **Sign in** on the website, then on the app — point out it's the same
   account and the same data.
2. **Add a mailbox in the app** (drawer → Add account → Connect with
   Google). Approve in the browser tab, watch it bounce back into the app
   with "Mailbox linked!".
3. Show the **same mailbox instantly on the website** (no refresh needed).
4. Open an email, **snooze it** to "Later today", show the Snoozed folder.
5. **Search** for something, then turn on airplane mode and show mail still
   reads. Compose a message offline → it lands in the **Outbox** → turn the
   network back on → Send now.
6. On the website: **Summarize** a long email, then run the **deliverability
   check** on a draft with the word "FREE!!!" in it.

## 3. Questions the audience may ask

**"Is this another Gmail?"** — No. GNmail doesn't store your mail; it reads
the mailboxes you already have (Gmail, Outlook, …) through standard,
decades-old protocols (IMAP for reading, SMTP for sending). Think of it as
one remote control for all your inboxes — plus AI help on top.

**"Where do passwords and tokens live?"** — In your private Firebase
database area, which only your login can read (enforced by security rules).
The app fetches them only at the moment it talks to your provider.

**"Can it run our own @gnmail addresses?"** — Yes, that's the roadmap: our
own mail server plugs in as just another provider ("custom"), so no app
changes are needed. The expensive part isn't the server, it's earning a
sending reputation (weeks of careful warm-up) — see `ARCHITECTURE.md`.

**"Yahoo? iCloud? My company's server?"** — Yes to all, via the manual form
with presets. Only Google/Microsoft get one-tap sign-in, because only they
let us register our app with them.

**"What breaks when offline?"** — Reading cached mail, searching, snoozing
and composing all work. Sending waits in the Outbox. Linking a *new*
mailbox needs a connection (it must verify the password with the provider).

## 4. Project map (for the technical half of the team)

- `src/` — the website (React). `App.jsx` shell, `components/InboxView.jsx`
  (list + AI), `components/ComposeModal.jsx` (editor + templates + spam
  check), `components/AccountManager.jsx` (OAuth + manual add),
  `services/geminiService.js` (AI calls), `lib/mailFolders.js` (folder
  model shared by sidebar and list).
- `server.js` — local/dev proxy + OAuth endpoints.
- `netlify/functions/api.js` — the same proxy, deployed (this is what the
  app talks to in production).
- `mobile/` — the Android app (Kotlin/Compose). `ui/` screens, `domain/`
  models, `data/` repositories, `core/` Room cache + network, `di/` Hilt.
- `admin/` — admin web + API (user management, audit log).
- `ARCHITECTURE.md` — how the whole thing scales; `mobile/README.md` —
  Android setup + release builds; `docs/GITHUB_SETUP.md` — secrets and
  releases; `docs/APP_VERIFICATION.md` — what we tested and how.

## 5. What the app doesn't have yet (honest Phase 2 list)

Everything else on the website is in the app. These four are website-only
today, with the design already proven there:

1. **AI summarize / smart replies / priority** — needs the Gemini key
   plumbed to mobile (currently a web env var).
2. **Compose attachments on mobile** — the server already accepts them;
   only the file picker + upload UI is missing.
3. **Templates on mobile** — the Firestore collection exists; needs the
   mobile picker UI.
4. **Draft sharing (PIN) on mobile** — the crypto + repository exist
   (`DraftCrypto`, `SharedDraftRepository`); needs the share/import UI.

None of these needs server changes — they are app-UI work reusing the exact
web logic linked above.
