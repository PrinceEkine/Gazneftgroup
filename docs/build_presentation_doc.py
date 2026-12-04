"""Generates docs/GNmail-App-Presentation.docx — the plain-English guide to
everything built in the GNmail app, for the team to read before presenting.

Run:  python docs/build_presentation_doc.py
Needs: pip install python-docx
"""
from docx import Document
from docx.shared import Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH

BRAND = RGBColor(0x25, 0x63, 0xEB)

doc = Document()
style = doc.styles["Normal"]
style.font.name = "Calibri"
style.font.size = Pt(11)

def title(text):
    t = doc.add_heading(text, level=0)
    for r in t.runs:
        r.font.color.rgb = BRAND
    return t

def h1(text):
    h = doc.add_heading(text, level=1)
    for r in h.runs:
        r.font.color.rgb = BRAND
    return h

def h2(text):
    return doc.add_heading(text, level=2)

def para(text, bold_prefix=None):
    p = doc.add_paragraph()
    if bold_prefix:
        r = p.add_run(bold_prefix)
        r.bold = True
    p.add_run(text)
    return p

def bullets(items):
    for item in items:
        if isinstance(item, tuple):
            p = doc.add_paragraph(style="List Bullet")
            r = p.add_run(item[0])
            r.bold = True
            p.add_run(item[1])
        else:
            doc.add_paragraph(item, style="List Bullet")

def numbered(items):
    for item in items:
        if isinstance(item, tuple):
            p = doc.add_paragraph(style="List Number")
            r = p.add_run(item[0])
            r.bold = True
            p.add_run(item[1])
        else:
            doc.add_paragraph(item, style="List Number")

def table(headers, rows):
    t = doc.add_table(rows=1 + len(rows), cols=len(headers))
    t.style = "Light Grid Accent 1"
    for i, htxt in enumerate(headers):
        cell = t.rows[0].cells[i]
        cell.text = ""
        r = cell.paragraphs[0].add_run(htxt)
        r.bold = True
    for ri, row in enumerate(rows, start=1):
        for ci, val in enumerate(row):
            t.rows[ri].cells[ci].text = val
    doc.add_paragraph()
    return t

# ---------------------------------------------------------------- title ---
title("GNmail Android App — Everything Built (Presentation Guide)")
para("For the team: read this before the presentation. It explains every "
     "screen and feature in plain words, what to say on stage, and how to "
     "answer hard questions.")
para("One-line version: GNmail is one mailbox app for all your email accounts "
     "— Gmail, Outlook, Yahoo, iCloud and company mail — with the same data on "
     "the app and the website.", bold_prefix="What is GNmail? ")

# ------------------------------------------------------------- opener ---
h1("1. Your 30-second opener")
para("“Most of us have three or four inboxes — Gmail for personal stuff, "
     "Outlook for work, maybe Yahoo from years ago. GNmail puts all of them "
     "in one beautiful app. Link a mailbox once and it appears on your phone "
     "and on the web, with offline reading, snooze, search, and AI help. "
     "And because we are a Nigerian company, it is built from day one for "
     "the NDPA data-protection law — age checks, consent, and one-tap data "
     "delete included.”")

# ------------------------------------------------------------ screens ---
h1("2. Every screen in the app")
h2("Sign in")
bullets([
    ("What it does: ", "email + password sign-in, new-account sign-up, or one-tap Google sign-in."),
    ("Say on stage: ", "“The app and the website share one login — sign in once, your mail follows you.”"),
])
h2("Age gate (after every sign-in)")
bullets([
    ("What it does: ", "asks for your birthday once. Adults pass through; ages 13–17 continue with a parent/guardian's email and consent tick; under-13s are refused and signed out, leaving no data behind. Everyone also ticks the Privacy Policy box here."),
    ("Say on stage: ", "“No child uses GNmail without protection. Only the birth year is stored — never the full birthday.”"),
])
h2("Inbox + navigation drawer")
bullets([
    ("What it does: ", "the Gmail-style side menu: GNmail title, Inbox / Outbox / Sent / Drafts / Snoozed with live count pills (“3 new”), an “All labels” section (Trash, Spam + every custom folder from your provider), your mailbox list, Add account, then Settings and Help & feedback — all in GNmail blue."),
    ("Say on stage: ", "“If you can use Gmail, you can use this — but it is our own design, our own colours.”"),
])
h2("Search")
bullets([
    ("What it does: ", "instant search across subject, sender and recipients of the open folder. Works offline because mail is cached on the phone."),
    ("Say on stage: ", "type a name, watch it filter with zero waiting — then turn on airplane mode and do it again."),
])
h2("Message view")
bullets([
    ("What it does: ", "full email with sender, date, formatted body, one-tap Reply, and the clock icon for snooze."),
    ("Say on stage: ", "“Clean reading view — and that clock is the snooze button.”"),
])
h2("Snooze")
bullets([
    ("What it does: ", "Later today / Tomorrow / This weekend / Next week, each showing the exact return date. Snoozed mail hides from the Inbox, waits in the Snoozed folder with a “Snoozed until …” chip, and pops back automatically."),
    ("Say on stage: ", "snooze a mail live, show it vanish, open the Snoozed folder."),
])
h2("Compose")
bullets([
    ("What it does: ", "To, Subject, Reply-To and message editor. A gentle buzz confirms a send. No connection? The message waits safely in the Outbox instead of being lost."),
    ("Say on stage: ", "“Offline is a first-class citizen: compose on a flight, it sends itself later.”"),
])
h2("Outbox")
bullets([
    ("What it does: ", "every unsent message with its error, a “Send now” retry and delete. Nothing fails silently."),
    ("Say on stage: ", "“This queue is our promise: your words are never silently lost.”"),
])
h2("Manage accounts + Add account")
bullets([
    ("What it does: ", "up to 20 mailboxes. One-tap Connect with Google / Microsoft (browser tab bounces straight back into the app), or the manual form with presets for Gmail, Outlook, Yahoo, iCloud and Other — including a Test button that verifies the password before saving."),
    ("Say on stage: ", "add a mailbox live. The “Mailbox linked!” pop is the crowd-pleaser."),
])
h2("Settings")
bullets([
    ("What it does: ", "profile name, accounts, deliverability guide, help, privacy policy — plus Download my data (a JSON copy of everything held) and Delete my account (permanent erase), and sign-out (which also wipes the on-phone mail cache)."),
    ("Say on stage: ", "“Your data rights are buttons, not emails to support.”"),
])
h2("Help & feedback + Deliverability guide")
bullets([
    ("What it does: ", "FAQs that answer real questions (app passwords? expired Google? offline?) and a plain-English manual for landing in inboxes instead of spam (SPF/DKIM/DMARC, content rules, warm-up)."),
    ("Say on stage: ", "“We teach deliverability instead of hiding it.”"),
])

# ---------------------------------------------------------- providers ---
h1("3. Accounts and providers — the full answer")
para("The app connects to any provider over the standard IMAP (reading) and "
     "SMTP (sending) protocols — the same decades-old standards every mail "
     "app uses.")
table(
    ["Provider", "How it connects", "What the user needs"],
    [
        ["Gmail", "One-tap Google sign-in, or app password", "Nothing / a Google App Password"],
        ["Outlook / Hotmail / Microsoft 365", "One-tap Microsoft sign-in, or app password", "Nothing / a Microsoft App Password"],
        ["Yahoo", "App password", "A Yahoo App Password"],
        ["iCloud", "App password", "An Apple App-Specific Password"],
        ["Anything else (Zoho, GMX, company mail)", "Manual IMAP/SMTP form", "Host names + ports"],
    ],
)
bullets([
    ("Why app passwords? ", "Providers block normal passwords in third-party apps. An app password is created once on the provider's site under Security settings."),
    ("Why does Google disconnect after 7 days? ", "Our Google integration is in Testing mode. Fix: re-add the account, or move the Cloud project to Production (one step + Google review)."),
    ("Outlook vs Microsoft 365? ", "Same thing to us — both use the Microsoft sign-in and the same servers."),
])

# --------------------------------------------------------------- ndpa ---
h1("4. Age gate and NDPA (our legal story)")
para("Nigeria's Data Protection Act 2023 (NDPA), enforced by the NDPC, is the "
     "law we built for. Key points and where each lives in the product:")
table(
    ["NDPA duty", "What GNmail does"],
    [
        ["Consent must be affirmative + provable", "Unticked privacy checkbox at the gate; timestamp + policy version stored"],
        ["Tell users before collecting (identity, purpose, rights…)", "Rewritten plain-English Privacy Policy, linked from sign-up and Settings"],
        ["Under-18s need parental consent + age check", "Blocking gate: under-13 refused, 13–17 need parent email + tick"],
        ["Access + portability", "“Download my data” JSON export (passwords/tokens excluded)"],
        ["Correction", "Edit display name in Settings"],
        ["Erasure + consent withdrawal", "“Delete my account” erases cloud + cache + login (double-confirmed)"],
        ["Collect little, keep briefly", "Birth year only; secrets never cached; sign-out wipes on-phone mail"],
        ["Breach duty (tell NDPC in 72h)", "Process duty — see docs/NDPA_COMPLIANCE.md playbook checklist"],
    ],
)
para("Say on stage: “Compliance is not a PDF somewhere — it is buttons in "
     "Settings, a gate after sign-in, and a policy a teenager can read.”")

# --------------------------------------------------------------- scope ---
h1("5. Honest scope: website-only for now (Phase 2)")
para("Everything above is in the app. These four website features are app "
     "Phase 2 — the server work is already done, only app UI remains:")
numbered([
    ("AI summarize / smart replies / priority flags ", "— needs the Gemini key plumbed to mobile."),
    ("Compose attachments on mobile ", "— server accepts them; file picker UI missing."),
    ("Templates on mobile ", "— the database collection exists; picker UI missing."),
    ("PIN draft-sharing on mobile ", "— crypto + repository exist; share UI missing."),
])
para("Say on stage if asked: “The website proves the design; the app gets "
     "them next, reusing the exact same logic.”")

# ---------------------------------------------------------------- demo ---
h1("6. Five-minute demo script")
numbered([
    "Sign in on the website, then the app — same account, same data.",
    "Add a mailbox in the app (drawer → Add account → Connect with Google). Approve, watch it bounce back with “Mailbox linked!”.",
    "Show the same mailbox instantly on the website.",
    "Open a mail, snooze it to Later today, show the Snoozed folder.",
    "Search for something; turn on airplane mode; keep reading; compose offline → Outbox → reconnect → Send now.",
    "Settings → Download my data (open the JSON); mention Delete my account.",
    "Close: “One remote control for all your inboxes — built for Nigerian law.”",
])

# ------------------------------------------------------------------ faq ---
h1("7. Tough questions and answers")
bullets([
    ("“Is this another Gmail?” ", "No — GNmail stores no mail. It reads the mailboxes you already have through standard protocols, plus AI help on top."),
    ("“Where do passwords live?” ", "In your private database area only you can read, used solely to talk to your provider. Never in exports, never in logs."),
    ("“Can you read my email?” ", "No backdoor: the proxy relays your requests with your credentials; AI sees an email only when you tap it."),
    ("“Under-13s?” ", "Refused at the gate and signed out, with nothing stored. Teens need a parent's recorded consent."),
    ("“What if you get hacked?” ", "Breach playbook: NDPC within 72 hours, direct notice to affected users, credential rotation. Process doc exists (docs/NDPA_COMPLIANCE.md)."),
    ("“Our own @gnmail addresses?” ", "On the roadmap: our server plugs in as just another provider with zero app changes. The real cost is earning sender reputation over weeks."),
    ("“iPhone?” ", "Android first; the architecture (Firebase + proxy API) is ready for iOS and already serves the web."),
])

# -------------------------------------------------------------- glossary ---
h1("8. Glossary (say it simply)")
table(
    ["Word", "What to say"],
    [
        ["IMAP / SMTP", "The standard languages mail apps use to read (IMAP) and send (SMTP)."],
        ["OAuth / one-tap sign-in", "“Sign in with Google” for mailboxes — no password typing, revokable any time."],
        ["App password", "A special password from the provider's Security page that lets GNmail in."],
        ["Outbox", "The visible waiting room for messages that couldn't send yet."],
        ["Snooze", "“Remind me about this mail later” — it hides, then returns."],
        ["NDPA / NDPC", "Nigeria's data-protection law / the commission enforcing it."],
        ["Release build", "The signed, shrunk, store-ready version of the app (built from git tags)."],
        ["Deep link", "The trick that bounces you from the browser back into the app after sign-in."],
    ],
)

doc.add_paragraph()
p = doc.add_paragraph("Generated from the GNmail repository — docs/build_presentation_doc.py")
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
doc.save("docs/GNmail-App-Presentation.docx")
print("Wrote docs/GNmail-App-Presentation.docx")
