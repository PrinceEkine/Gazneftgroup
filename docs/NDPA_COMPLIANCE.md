# NDPA compliance — what the law says and what we did

Nigeria's **Data Protection Act 2023 (NDPA)**, enforced by the **NDPC**, plus
its GAID 2025 implementation directive. This note maps each relevant duty to
what GNmail implements in code, and lists what the **team** must still do
(lawyers, process, registrations — not code).

> This is an engineering compliance map, not legal advice. Have counsel
> review before launch.

## 1. The duties that touch GNmail

| # | Duty (NDPA) | What it means for us |
|---|---|---|
| 1 | Lawful basis + provable consent (ss.19–20) | Sign-up needs a real legal basis, and consent must be affirmative (never pre-ticked) with proof we can show. |
| 2 | Pre-collection notice (s.27) | Before taking data, tell users who we are, why, the basis, who else gets it, their rights, and retention. |
| 3 | Children (s.31) | Under-18s need parental/guardian consent **with age verification**. |
| 4 | Data-subject rights (ss.34–37) | Access, portability, correction, erasure, objection/restriction, consent withdrawal, complaint to NDPC. |
| 5 | Principles: minimisation, accuracy, storage limitation, security (s.39) | Collect little, keep briefly, protect always. |
| 6 | Breach notification (s.40) | Tell the NDPC within **72 hours**; tell affected users directly where risk is high. |
| 7 | Accountability: DPO, DPIA, registration, audits | DPO designation, impact assessments for risky processing, NDPC registration for major controllers, annual audit returns. |
| 8 | Cross-border transfers | Data leaving Nigeria needs safeguards or explicit consent. |

## 2. What the app + website implement

| Duty | Implementation | Where |
|---|---|---|
| Provable consent | Privacy-policy checkbox (unchecked by default) blocks the age gate from continuing; timestamp + policy version (`v1-ndpa`) stored on the profile | `AgeGateScreen.kt`, `AgeGate.jsx`, `AuthRepository.saveAgeGate` |
| Pre-collection notice | Rewritten policy: identity, bases (consent + contract), purposes, recipients, rights, retention, breaches | `PrivacyPolicy.jsx` (linked from sign-up gate, app Settings, website) |
| Children | Blocking age check after every sign-in (email **and** Google): under-13 refused + signed out with no data kept; 13–17 need parent/guardian email + consent tick; only birth *year* stored | `AgeGate.kt`, `AgeGateScreen.kt`, `AgeGate.jsx`, `AuthViewModel`/`App.jsx` gating |
| Access + portability | "Download my data" → JSON export (profile, mailboxes **without** passwords/tokens, drafts, templates) | `AuthRepository.exportUserDataJson`, `SettingsViewModel`, `App.jsx handleDownloadData` |
| Correction | Edit display name in Settings | `AuthRepository.updateDisplayName` |
| Erasure + withdrawal | "Delete my account" → batched delete of every cloud doc + login + on-device cache, with double confirm | `AuthRepository.deleteAllUserData`, `SettingsViewModel`, `App.jsx handleDeleteAccount` |
| Minimisation | Birth year only; secrets fetched on demand, never cached; envelope-only mail sync; no tracking SDKs beyond crash reports | `AccountRepository`, `MessageRemoteMediator` |
| Storage limitation | Sign-out wipes the on-device mail cache; deletion wipes the cloud | `signOutAndClearCache` |
| Security | Firebase user-scoped rules (users touch only `/users/{uid}`), TLS everywhere, tokens never in exports/share files | `firestore.rules`, `exportUserDataJson` redaction |
| Google Limited Use | Policy + token handling unchanged; tokens only power user-initiated actions | `PrivacyPolicy.jsx` |

## 3. What the TEAM must still do (not code)

- [ ] **Appoint a Data Protection Officer** and publish their contact in this
      policy (replace the placeholder team email with a `privacy@` address).
- [ ] **Register with the NDPC** if GNmail qualifies as a controller of
      major importance (large user base / sensitive processing), and file
      annual Compliance Audit Returns.
- [ ] **Run a DPIA** for the mailbox-credential store (high-risk processing)
      and record it.
- [ ] **Breach playbook**: who decides, who notifies the NDPC within 72h,
      message templates for affected users. Keep it next to this file.
- [ ] **Cross-border assessment**: Firebase + Gmail + Gemini process data
      outside Nigeria — record the safeguard relied on for each (provider
      SCCs/DPA) and re-check against NDPC guidance yearly.
- [ ] **Cookie/consent notice on the marketing site** (GAID requires
      conspicuous notices) if tracking is ever added — the app itself needs
      none.
- [ ] **Re-consent on policy change**: bump `PRIVACY_POLICY_VERSION`
      (`v1-ndpa` → `v2-…`) and gate users who consented to an older version.
- [ ] **Retention schedule**: confirm backups (if any) inherit deletion;
      Firestore has none by default — keep it that way or document it.
- [ ] Get counsel to review `PrivacyPolicy.jsx` before public launch.

## 4. Limits we should be honest about

- **Parental consent is self-declared.** Like most consumer apps, we record a
  tick + parent email but don't verify the parent's identity (no NIN/phone
  check). That matches industry practice for this risk level; the DPIA
  should explicitly accept it.
- **Providers hold the real mail.** Deleting a GNmail account erases *our*
  data; the user's mail still lives at Google/Microsoft/etc. Both delete
  dialogs say this plainly.
- **No automated decisions.** Priority flags and spam scores are advisory
  labels, never decisions with legal effect — but the DPIA should note the
  Gemini data flow.
