import React from 'react';
import { Shield, ArrowLeft, Mail, Lock, Eye, FileText, Baby, Globe, Trash2, Download, Bell } from 'lucide-react';
export default function PrivacyPolicy({ onBack }) {
    return (<div className="min-h-screen bg-white dark:bg-slate-950 text-slate-600 dark:text-slate-300 p-6 md:p-12 overflow-y-auto custom-scrollbar">
      <div className="max-w-3xl mx-auto">
        <button onClick={onBack} className="flex items-center gap-2 text-slate-500 hover:text-slate-900 dark:hover:text-white transition-colors mb-8 group">
          <ArrowLeft size={20} className="group-hover:-translate-x-1 transition-transform"/>
          Back to App
        </button>

        <div className="flex items-center gap-4 mb-12">
          <div className="w-12 h-12 bg-blue-600 rounded-xl flex items-center justify-center shadow-lg shadow-blue-600/20">
            <Shield className="text-white" size={24}/>
          </div>
          <div>
            <h1 className="text-3xl font-bold text-slate-900 dark:text-white">Privacy Policy</h1>
            <p className="text-slate-500">Version v1-ndpa · Last updated: November 2026</p>
          </div>
        </div>

        <div className="space-y-12">
          <section>
            <h2 className="text-xl font-bold text-slate-900 dark:text-white mb-4 flex items-center gap-2">
              <Eye className="text-blue-600 dark:text-blue-500" size={20}/>
              Who we are
            </h2>
            <p className="leading-relaxed">
              Gazneftgroups ("we," "our," or "us") provides GNmail, a web and Android
              mail client that lets you read and send mail from mailboxes you already own.
              Under the <strong>Nigeria Data Protection Act 2023 (NDPA)</strong> we are the
              <strong> data controller</strong> for your GNmail account data. Contact our team
              at <span className="text-blue-600 dark:text-blue-400">princegogoekine@gmail.com</span> for
              anything in this policy.
            </p>
          </section>

          <section>
            <h2 className="text-xl font-bold text-slate-900 dark:text-white mb-4 flex items-center gap-2">
              <Mail className="text-blue-600 dark:text-blue-500" size={20}/>
              What we collect, and why
            </h2>
            <p className="leading-relaxed mb-4">
              We collect the minimum needed to run the service. Lawful bases under the
              NDPA are <strong>your consent</strong> (given at sign-up) and
              <strong> performance of our contract</strong> to provide the mail service:
            </p>
            <ul className="list-disc list-inside space-y-2">
              <li><strong>Account:</strong> name, email, profile picture, birth <em>year</em> and age band (never your full date of birth).</li>
              <li><strong>Linked mailboxes:</strong> provider, server hosts, and the app password or OAuth tokens needed to read/send your mail. Tokens are used only for actions you initiate.</li>
              <li><strong>Your content:</strong> drafts, templates, and (on the app) a cache of recently synced mail so you can read offline.</li>
              <li><strong>Consent records:</strong> when you agreed to this policy and, for teens, parental consent details.</li>
              <li><strong>Diagnostics:</strong> crash reports on the Android app (Firebase Crashlytics).</li>
            </ul>
            <p className="leading-relaxed mt-4">
              We do <strong>not</strong> sell your data, show ads, or use your emails to
              train models. AI features (summaries, smart replies) send the open email to
              Meta Muse (Standard mode — never used for training) only when you tap them.
            </p>
          </section>

          <section>
            <h2 className="text-xl font-bold text-slate-900 dark:text-white mb-4 flex items-center gap-2">
              <Baby className="text-blue-600 dark:text-blue-500" size={20}/>
              Children
            </h2>
            <p className="leading-relaxed">
              GNmail is only for people aged <strong>13 and over</strong>. Everyone confirms
              their age after sign-in: under-13s are refused and signed out, and ages
              13–17 need a <strong>parent or guardian's consent</strong> before continuing.
            </p>
          </section>

          <section>
            <h2 className="text-xl font-bold text-slate-900 dark:text-white mb-4 flex items-center gap-2">
              <Lock className="text-blue-600 dark:text-blue-500" size={20}/>
              Google user data
            </h2>
            <div className="bg-slate-50 dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-2xl p-6 space-y-4">
              <ul className="list-disc list-inside space-y-2 text-sm">
                <li><span className="text-blue-600 dark:text-blue-400 font-semibold">Authentication:</span> Google OAuth verifies your identity and links Gmail accounts.</li>
                <li><span className="text-blue-600 dark:text-blue-400 font-semibold">Email access:</span> the <code className="bg-slate-200 dark:bg-slate-800 px-1 rounded text-pink-600 dark:text-pink-400">mail.google.com</code> scope lets you read, search, and send through our interface.</li>
                <li><span className="text-blue-600 dark:text-blue-400 font-semibold">Storage:</span> we do NOT keep a copy of your emails on our servers; mail is fetched in real time and cached only on your device for offline reading.</li>
                <li><span className="text-blue-600 dark:text-blue-400 font-semibold">Tokens:</span> OAuth tokens are stored in your private, access-controlled database area and used only for actions you initiate.</li>
              </ul>
              <div className="mt-4 p-4 bg-blue-600/5 dark:bg-blue-500/10 border border-blue-500/20 rounded-xl">
                <p className="text-xs leading-relaxed italic">
                  Gazneftgroups's use and transfer to any other app of information received from Google APIs will adhere to the <a href="https://developers.google.com/terms/api-services-user-data-policy#additional_requirements_for_specific_api_scopes" target="_blank" rel="noopener noreferrer" className="text-blue-600 dark:text-blue-400 underline">Google API Service User Data Policy</a>, including the Limited Use requirements.
                </p>
              </div>
            </div>
          </section>

          <section>
            <h2 className="text-xl font-bold text-slate-900 dark:text-white mb-4 flex items-center gap-2">
              <Globe className="text-blue-600 dark:text-blue-500" size={20}/>
              Who else sees your data
            </h2>
            <ul className="list-disc list-inside space-y-2">
              <li><strong>Your mail providers</strong> (Google, Microsoft, Yahoo, Apple, …) — necessarily, to fetch and send your mail.</li>
              <li><strong>Google Firebase</strong> — hosts login and your private database (encrypted in transit and at rest).</li>
              <li><strong>Meta Muse</strong> — only the email you open, only when you use an AI feature. Standard mode: Meta does not train on your data.</li>
            </ul>
            <p className="leading-relaxed mt-4">
              Some of these process data outside Nigeria. We rely on the providers'
              contractual safeguards for such transfers and will update this policy as
              the NDPC issues further cross-border guidance.
            </p>
          </section>

          <section>
            <h2 className="text-xl font-bold text-slate-900 dark:text-white mb-4 flex items-center gap-2">
              <FileText className="text-blue-600 dark:text-blue-500" size={20}/>
              Your rights (NDPA Part VI)
            </h2>
            <p className="leading-relaxed mb-4">
              You can exercise these yourself, any time — in the app under
              <strong> Settings</strong>, or on the website from the sidebar:
            </p>
            <ul className="list-disc list-inside space-y-2">
              <li className="flex gap-2"><Download size={16} className="mt-1 shrink-0 text-blue-600 dark:text-blue-500"/><span><strong>Access &amp; portability</strong> — "Download my data" gives you a JSON copy of everything we hold (login secrets excluded).</span></li>
              <li><strong>Correction</strong> — edit your display name in Settings; mailbox labels can be re-added any time.</li>
              <li className="flex gap-2"><Trash2 size={16} className="mt-1 shrink-0 text-blue-600 dark:text-blue-500"/><span><strong>Erasure &amp; consent withdrawal</strong> — "Delete my account" permanently erases your profile, mailboxes, drafts, templates and cached mail.</span></li>
              <li><strong>Objection</strong> — email us and we will restrict processing while we review.</li>
              <li><strong>Complain</strong> — to the Nigeria Data Protection Commission (NDPC) if you feel we mishandled your data.</li>
            </ul>
          </section>

          <section>
            <h2 className="text-xl font-bold text-slate-900 dark:text-white mb-4 flex items-center gap-2">
              <Bell className="text-blue-600 dark:text-blue-500" size={20}/>
              Retention &amp; breaches
            </h2>
            <p className="leading-relaxed">
              We keep your data only while your account exists: deleting your account
              erases it, and signing out of the app wipes the on-device mail cache.
              If a breach ever puts your data at risk, we will notify the NDPC within
              72 hours and inform you directly where the risk is high.
            </p>
          </section>

          <section className="pt-8 border-t border-slate-200 dark:border-slate-800">
            <h2 className="text-xl font-bold text-slate-900 dark:text-white mb-4">Contact us</h2>
            <p className="leading-relaxed">
              Questions, rights requests, or parental concerns:
              <br />
              <span className="text-blue-600 dark:text-blue-400">princegogoekine@gmail.com</span>
            </p>
          </section>
        </div>

        <div className="mt-20 text-center text-slate-500 dark:text-slate-600 text-sm">
          &copy; 2026 Gazneftgroups. All rights reserved.
        </div>
      </div>
    </div>);
}
