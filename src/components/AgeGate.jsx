import React, { useState } from 'react';
import { Cake, Users, AlertCircle, Loader2, ShieldCheck } from 'lucide-react';
import { motion } from 'motion/react';
import { auth, db } from '../lib/firebase';
import { doc, setDoc, serverTimestamp } from 'firebase/firestore';
import { deleteUser } from 'firebase/auth';

/** Blocking age check. Only the birth year is stored — never the full date of birth. */
export function ageBandFor(birthday, today = new Date()) {
    const birth = new Date(birthday + 'T00:00:00');
    let age = today.getFullYear() - birth.getFullYear();
    const hadBirthday =
        today.getMonth() > birth.getMonth() ||
        (today.getMonth() === birth.getMonth() && today.getDate() >= birth.getDate());
    if (!hadBirthday) age -= 1;
    if (age < 13) return 'under13';
    if (age < 18) return 'teen';
    return 'adult';
}

export const PRIVACY_POLICY_VERSION = 'v1-ndpa';

// Firestore writes can hang indefinitely when the backend is unreachable
// (offline-first SDK: the write waits for an ack that never comes). Never
// leave the user on a permanent spinner — fail loud after 20 seconds.
const withTimeout = (promise, ms, message) => Promise.race([
    promise,
    new Promise((_, reject) => setTimeout(() => reject(new Error(message)), ms)),
]);

export default function AgeGate({ user, onVerified, onSignedOut }) {
    const [step, setStep] = useState('birthday');
    const [birthday, setBirthday] = useState('');
    const [parentEmail, setParentEmail] = useState('');
    const [consentChecked, setConsentChecked] = useState(false);
    const [privacyChecked, setPrivacyChecked] = useState(false);
    const [isSaving, setIsSaving] = useState(false);
    const [error, setError] = useState(null);

    const todayIso = new Date().toISOString().slice(0, 10);

    const save = async (band, consent) => {
        setIsSaving(true);
        setError(null);
        try {
            await withTimeout(setDoc(doc(db, 'users', user.uid), {
                birthYear: parseInt(birthday.slice(0, 4), 10),
                ageBand: band,
                parentalConsent: consent,
                parentEmail: consent && parentEmail ? parentEmail.trim() : null,
                ageCheckedAt: serverTimestamp(),
                privacyConsentAt: serverTimestamp(),
                privacyPolicyVersion: PRIVACY_POLICY_VERSION,
            }, { merge: true }), 20000, "The server didn't respond in 20 seconds. Check your connection and try again.");
            onVerified();
        } catch (err) {
            setError(err.message || "Couldn't save. Try again.");
        } finally {
            setIsSaving(false);
        }
    };

    const handleBirthdayContinue = () => {
        if (!birthday) return;
        const band = ageBandFor(birthday);
        if (band === 'adult') save('adult', true);
        else if (band === 'teen') setStep('consent');
        else setStep('blocked');
    };

    const handleBlockedExit = async () => {
        setIsSaving(true);
        try {
            if (auth.currentUser) await deleteUser(auth.currentUser);
        } catch { /* ignored: the sign-out below still locks the app */ }
        onSignedOut();
    };

    return (
        <div className="min-h-screen bg-white dark:bg-slate-950 flex items-center justify-center p-4">
            <motion.div
                initial={{ opacity: 0, y: 20 }}
                animate={{ opacity: 1, y: 0 }}
                className="max-w-md w-full bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-3xl p-8 text-center shadow-2xl"
            >
                {step === 'birthday' && (
                    <>
                        <div className="w-14 h-14 rounded-2xl bg-blue-600/10 text-blue-600 dark:text-blue-400 flex items-center justify-center mx-auto mb-4">
                            <Cake size={28} />
                        </div>
                        <h1 className="text-2xl font-bold text-slate-900 dark:text-white mb-2">How old are you?</h1>
                        <p className="text-sm text-slate-500 dark:text-slate-400 mb-6">
                            GNmail asks everyone once, so younger users get the right protection.
                            Only your birth year is kept.
                        </p>
                        <input
                            type="date"
                            value={birthday}
                            max={todayIso}
                            onChange={(e) => setBirthday(e.target.value)}
                            className="w-full bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-700 rounded-xl py-3 px-4 text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500/50"
                        />
                        <label className="mt-4 flex items-start gap-3 text-left cursor-pointer">
                            <input
                                type="checkbox"
                                checked={privacyChecked}
                                onChange={(e) => setPrivacyChecked(e.target.checked)}
                                className="mt-1 w-4 h-4 accent-blue-600"
                            />
                            <span className="text-sm text-slate-600 dark:text-slate-300">
                                I have read and agree to the{' '}
                                <a
                                    href="?page=privacy"
                                    target="_blank"
                                    rel="noopener noreferrer"
                                    className="text-blue-600 dark:text-blue-400 underline"
                                    onClick={(e) => e.stopPropagation()}
                                >
                                    Privacy Policy
                                </a>.
                            </span>
                        </label>
                        {error && <p className="mt-4 text-xs text-red-500 bg-red-500/10 p-3 rounded-lg">{error}</p>}
                        <button
                            onClick={handleBirthdayContinue}
                            disabled={!birthday || !privacyChecked || isSaving}
                            className="mt-4 w-full bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white font-bold py-3 px-6 rounded-xl transition-all flex items-center justify-center gap-2"
                        >
                            {isSaving ? <Loader2 className="animate-spin" size={20} /> : 'Continue'}
                        </button>
                    </>
                )}

                {step === 'consent' && (
                    <>
                        <div className="w-14 h-14 rounded-2xl bg-blue-600/10 text-blue-600 dark:text-blue-400 flex items-center justify-center mx-auto mb-4">
                            <Users size={28} />
                        </div>
                        <h1 className="text-2xl font-bold text-slate-900 dark:text-white mb-2">One more step</h1>
                        <p className="text-sm text-slate-500 dark:text-slate-400 mb-6">
                            You're under 18, so a parent or guardian needs to agree to you
                            using GNmail. Ask them now — it takes ten seconds.
                        </p>
                        <input
                            type="email"
                            value={parentEmail}
                            onChange={(e) => setParentEmail(e.target.value)}
                            placeholder="Parent / guardian email"
                            className="w-full bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-700 rounded-xl py-3 px-4 text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500/50 placeholder:text-slate-400"
                        />
                        <label className="mt-4 flex items-start gap-3 text-left cursor-pointer">
                            <input
                                type="checkbox"
                                checked={consentChecked}
                                onChange={(e) => setConsentChecked(e.target.checked)}
                                className="mt-1 w-4 h-4 accent-blue-600"
                            />
                            <span className="text-sm text-slate-600 dark:text-slate-300">
                                I am the parent/guardian, or I have their permission to use GNmail.
                            </span>
                        </label>
                        {error && <p className="mt-4 text-xs text-red-500 bg-red-500/10 p-3 rounded-lg">{error}</p>}
                        <button
                            onClick={() => save('teen', true)}
                            disabled={!consentChecked || !parentEmail.includes('@') || isSaving}
                            className="mt-4 w-full bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white font-bold py-3 px-6 rounded-xl transition-all flex items-center justify-center gap-2"
                        >
                            {isSaving ? <Loader2 className="animate-spin" size={20} /> : 'I agree — continue'}
                        </button>
                    </>
                )}

                {step === 'blocked' && (
                    <>
                        <div className="w-14 h-14 rounded-2xl bg-red-500/10 text-red-500 flex items-center justify-center mx-auto mb-4">
                            <AlertCircle size={28} />
                        </div>
                        <h1 className="text-2xl font-bold text-slate-900 dark:text-white mb-2">Sorry, you're too young</h1>
                        <p className="text-sm text-slate-500 dark:text-slate-400 mb-6">
                            GNmail is only for people aged 13 and over. Your sign-in will be
                            removed. Please come back with a parent or guardian when you're older!
                        </p>
                        <button
                            onClick={handleBlockedExit}
                            disabled={isSaving}
                            className="w-full bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white font-bold py-3 px-6 rounded-xl transition-all flex items-center justify-center gap-2"
                        >
                            {isSaving ? <Loader2 className="animate-spin" size={20} /> : 'OK, sign me out'}
                        </button>
                    </>
                )}

                <p className="mt-6 flex items-center justify-center gap-1.5 text-[10px] text-slate-400 uppercase font-bold tracking-widest">
                    <ShieldCheck size={12} /> Protected by the GNmail age check
                </p>
            </motion.div>
        </div>
    );
}
