import React, { useState, useEffect } from 'react';
import { Inbox, Send, FileText, Trash2, AlertCircle, Plus, Settings, LogOut, Clock, ChevronDown, Folder, SendHorizontal, Search, RefreshCw, User, Menu, X, Lock, AtSign, ArrowLeft, Loader2, Sun, Moon, ShieldCheck, ExternalLink } from 'lucide-react';
import { auth, db, firebaseConfigError } from './lib/firebase';
import { apiFetch } from './lib/apiBase';
import { onAuthStateChanged, signOut, GoogleAuthProvider, signInWithPopup, createUserWithEmailAndPassword, signInWithEmailAndPassword, sendPasswordResetEmail, updateProfile, deleteUser } from 'firebase/auth';
import { collection, onSnapshot, query, where, doc, setDoc, getDoc, getDocs, writeBatch, deleteDoc } from 'firebase/firestore';
import { motion, AnimatePresence } from 'motion/react';
import { cn } from './lib/utils';
import AccountManager from './components/AccountManager';
import CommandPalette from './components/CommandPalette';
import AgeGate from './components/AgeGate';
import InboxView from './components/InboxView';
import ComposeModal from './components/ComposeModal';
import DeliverabilityGuide from './components/DeliverabilityGuide';
import LandingPage from './components/LandingPage';
import PrivacyPolicy from './components/PrivacyPolicy';
import { Logo } from './components/Logo';
import { classifyListedFolder, customFolderId, fetchAccountFolders, folderLabel, } from './lib/mailFolders';
// Admin console URL (VITE_ADMIN_URL). The sidebar link only renders when this
// is set AND the signed-in user's token carries the admin claim — the admin
// URL is never shown to non-admins or on the public landing page.
const ADMIN_CONSOLE_URL = import.meta.env.VITE_ADMIN_URL;
export default function App() {
    const [user, setUser] = useState(null);
    const [accounts, setAccounts] = useState([]);
    const [selectedAccountId, setSelectedAccountId] = useState('all');
    const [activeFolder, setActiveFolder] = useState('inbox');
    const [customFolders, setCustomFolders] = useState([]);
    const [foldersLoading, setFoldersLoading] = useState(false);
    const [foldersError, setFoldersError] = useState(null);
    const [foldersNonce, setFoldersNonce] = useState(0);
    const [moreOpen, setMoreOpen] = useState(true);
    const [queuedCount, setQueuedCount] = useState(0);
    const [isAccountManagerOpen, setIsAccountManagerOpen] = useState(false);
    const [isComposeOpen, setIsComposeOpen] = useState(false);
    const [draftToEdit, setDraftToEdit] = useState(undefined);
    const [isDeliverabilityGuideOpen, setIsDeliverabilityGuideOpen] = useState(false);
    const [isSidebarOpen, setIsSidebarOpen] = useState(() => typeof window === 'undefined' || window.innerWidth >= 1024);
    const [searchQuery, setSearchQuery] = useState('');
    const [isDarkMode, setIsDarkMode] = useState(() => {
        const stored = typeof window !== 'undefined' ? localStorage.getItem('gnmail-theme') : null;
        if (stored)
            return stored === 'dark';
        return typeof window !== 'undefined' && window.matchMedia('(prefers-color-scheme: dark)').matches;
    });
    const [isPaletteOpen, setIsPaletteOpen] = useState(false);
    const [showLanding, setShowLanding] = useState(true);
    const [showPrivacy, setShowPrivacy] = useState(window.location.search.includes('page=privacy'));
    const [ageGate, setAgeGate] = useState('loading'); // loading | needed | verified | timeout
    const [isAdmin, setIsAdmin] = useState(false);
    useEffect(() => {
        const handlePopState = () => {
            setShowPrivacy(window.location.search.includes('page=privacy'));
        };
        window.addEventListener('popstate', handlePopState);
        return () => window.removeEventListener('popstate', handlePopState);
    }, []);
    const togglePrivacy = (show) => {
        setShowPrivacy(show);
        const url = new URL(window.location.href);
        if (show) {
            url.searchParams.set('page', 'privacy');
        }
        else {
            url.searchParams.delete('page');
        }
        window.history.pushState({}, '', url);
    };
    useEffect(() => {
        if (isDarkMode) {
            document.documentElement.classList.add('dark');
            localStorage.setItem('gnmail-theme', 'dark');
        }
        else {
            document.documentElement.classList.remove('dark');
            localStorage.setItem('gnmail-theme', 'light');
        }
    }, [isDarkMode]);
    useEffect(() => {
        if (!user)
            return;
        const onKey = (e) => {
            if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
                e.preventDefault();
                setIsPaletteOpen((v) => !v);
            }
        };
        window.addEventListener('keydown', onKey);
        return () => window.removeEventListener('keydown', onKey);
    }, [user]);
    const paletteActions = [
        { id: 'compose', label: 'Compose new message', keywords: 'write new send', hint: 'C', run: () => setIsComposeOpen(true) },
        { id: 'inbox', label: 'Go to Inbox', keywords: 'folder mail', run: () => setActiveFolder('inbox') },
        { id: 'outbox', label: 'Go to Outbox', keywords: 'folder queued scheduled', run: () => setActiveFolder('outbox') },
        { id: 'sent', label: 'Go to Sent', keywords: 'folder', run: () => setActiveFolder('sent') },
        { id: 'drafts', label: 'Go to Drafts', keywords: 'folder', run: () => setActiveFolder('drafts') },
        { id: 'snoozed', label: 'Go to Snoozed', keywords: 'folder later', run: () => setActiveFolder('snoozed') },
        { id: 'trash', label: 'Go to Trash', keywords: 'folder deleted', run: () => setActiveFolder('trash') },
        { id: 'spam', label: 'Go to Spam', keywords: 'folder junk', run: () => setActiveFolder('spam') },
        { id: 'accounts', label: 'Manage accounts', keywords: 'settings mailbox add', run: () => setIsAccountManagerOpen(true) },
        { id: 'guide', label: 'Open deliverability guide', keywords: 'help spam score', run: () => setIsDeliverabilityGuideOpen(true) },
        { id: 'theme', label: isDarkMode ? 'Switch to light mode' : 'Switch to dark mode', keywords: 'appearance', run: () => setIsDarkMode((v) => !v) },
        { id: 'folders', label: 'Reload folders', keywords: 'refresh sync', run: () => setFoldersNonce((n) => n + 1) },
        { id: 'data', label: 'Download my data', keywords: 'export backup', run: () => handleDownloadData() },
        { id: 'privacy', label: 'Open privacy policy', keywords: 'legal', run: () => togglePrivacy(true) },
        { id: 'logout', label: 'Sign out', keywords: 'exit log out', run: () => handleLogout() },
    ];
    // Auth States
    const [authMode, setAuthMode] = useState('login');
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [displayName, setDisplayName] = useState('');
    const [isLoading, setIsLoading] = useState(false);
    const [error, setError] = useState(null);
    const [message, setMessage] = useState(null);
    useEffect(() => {
        let stopAccounts = null;
        const unsubscribe = onAuthStateChanged(auth, (user) => {
            setUser(user);
            if (user) {
                // Custom claims ride inside the ID token — no extra request.
                user.getIdTokenResult().then((t) => setIsAdmin(t.claims.admin === true)).catch(() => setIsAdmin(false));
                // Sync user profile to Firestore
                const userRef = doc(db, 'users', user.uid);
                setDoc(userRef, {
                    uid: user.uid,
                    email: user.email,
                    displayName: user.displayName,
                    photoURL: user.photoURL,
                    updatedAt: new Date().toISOString()
                }, { merge: true });
                const ageTimeout = setTimeout(() => setAgeGate('timeout'), 20000);
                getDoc(userRef).then((snap) => {
                    clearTimeout(ageTimeout);
                    const data = snap.data() || {};
                    const band = data.ageBand;
                    const verified = band === 'adult' ||
                        (band === 'teen' && data.parentalConsent === true);
                    setAgeGate(verified ? 'verified' : 'needed');
                }).catch(() => { clearTimeout(ageTimeout); setAgeGate('needed'); });
                // Listen for accounts
                const accountsRef = collection(db, 'users', user.uid, 'accounts');
                stopAccounts?.();
                stopAccounts = onSnapshot(accountsRef, (snapshot) => {
                    const accs = snapshot.docs.map(doc => ({ id: doc.id, ...doc.data() }));
                    setAccounts(accs);
                }, () => setAccounts([]));
            } else {
                // Signed out: stop the previous user's listener so nothing of
                // theirs lingers in memory or races a new sign-in.
                stopAccounts?.();
                stopAccounts = null;
                setAgeGate('loading');
                setAccounts([]);
                setIsAdmin(false);
            }
        });
        return () => { stopAccounts?.(); unsubscribe(); };
    }, []);
    // Load each account's real folder list (IMAP LIST) once accounts arrive.
    // Standard folders are classified out; the remainder is shown under "More".
    // A single account failing still shows the folders that did load.
    useEffect(() => {
        if (accounts.length === 0) {
            setCustomFolders([]);
            setFoldersError(null);
            return;
        }
        let cancelled = false;
        setFoldersLoading(true);
        setFoldersError(null);
        (async () => {
            const seen = new Map();
            let failures = 0;
            await Promise.all(accounts.map(async (acc) => {
                try {
                    const listed = await fetchAccountFolders(acc);
                    for (const f of listed) {
                        if (classifyListedFolder(acc.provider, f) !== null)
                            continue;
                        if (!seen.has(f.path)) {
                            const id = customFolderId(f.path);
                            seen.set(f.path, {
                                id,
                                path: f.path,
                                label: f.name && f.name.length > 0 ? f.name : folderLabel(id),
                            });
                        }
                    }
                }
                catch (err) {
                    failures += 1;
                }
            }));
            if (cancelled)
                return;
            setFoldersLoading(false);
            if (failures === accounts.length) {
                setFoldersError('Could not load folders from your accounts.');
                return;
            }
            setCustomFolders([...seen.values()].sort((a, b) => a.label.localeCompare(b.label)));
        })();
        return () => { cancelled = true; };
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [accounts, foldersNonce]);
    // Outbox badge: queued (failed-send) drafts in the current scope.
    useEffect(() => {
        if (!user) {
            setQueuedCount(0);
            return;
        }
        const q = query(collection(db, 'users', user.uid, 'drafts'), where('status', 'in', ['queued', 'scheduled']));
        return onSnapshot(q, (snapshot) => {
            const docs = snapshot.docs.map((d) => d.data());
            setQueuedCount(selectedAccountId === 'all'
                ? docs.length
                : docs.filter((d) => d.accountId === selectedAccountId).length);
        });
    }, [user, selectedAccountId]);
    const handleGoogleLogin = async () => {
        setIsLoading(true);
        setError(null);
        const provider = new GoogleAuthProvider();
        try {
            await signInWithPopup(auth, provider);
        }
        catch (error) {
            setError(error.message);
        }
        finally {
            setIsLoading(false);
        }
    };
    const handleEmailAuth = async (e) => {
        e.preventDefault();
        setIsLoading(true);
        setError(null);
        setMessage(null);
        try {
            if (authMode === 'login') {
                await signInWithEmailAndPassword(auth, email, password);
            }
            else if (authMode === 'register') {
                const userCredential = await createUserWithEmailAndPassword(auth, email, password);
                await updateProfile(userCredential.user, { displayName });
            }
            else if (authMode === 'forgot') {
                await sendPasswordResetEmail(auth, email);
                setMessage("Password reset email sent! Check your inbox.");
            }
        }
        catch (error) {
            setError(error.message);
        }
        finally {
            setIsLoading(false);
        }
    };
    const handleLogout = () => signOut(auth);

    const handleDownloadData = async () => {
        try {
            const userRef = doc(db, 'users', user.uid);
            const profile = (await getDoc(userRef)).data() || {};
            const readCollection = async (name) => {
                const snap = await getDocs(collection(db, 'users', user.uid, name));
                return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
            };
            const accountsData = (await readCollection('accounts')).map((a) => {
                // Secrets live server-side and are never readable here; legacy
                // plaintext fields (pre-migration) are dropped defensively.
                const { password, accessToken, refreshToken, expiryDate, ...rest } = a;
                return rest;
            });
            const exportData = {
                exportedAt: new Date().toISOString(),
                profile,
                accounts: accountsData,
                drafts: await readCollection('drafts'),
                templates: await readCollection('templates'),
            };
            const blob = new Blob([JSON.stringify(exportData, null, 2)], { type: 'application/json' });
            const url = URL.createObjectURL(blob);
            const link = document.createElement('a');
            link.href = url;
            link.download = 'gnmail-my-data.json';
            link.click();
            URL.revokeObjectURL(url);
        } catch (err) {
            alert("Couldn't export your data: " + err.message);
        }
    };

    const handleDeleteAccount = async () => {
        if (!confirm("Delete your GNmail account? This permanently erases your profile, linked mailboxes, drafts and templates. Your mail stays with your providers. This cannot be undone.")) return;
        if (!confirm("Last chance: type OK only if you're sure. Delete everything?")) return;
        try {
            const userRef = doc(db, 'users', user.uid);
            // Linked mailboxes go through the server so their encrypted
            // credentials are destroyed, not orphaned.
            const linked = await getDocs(collection(db, 'users', user.uid, 'accounts'));
            for (const a of linked.docs) {
                await apiFetch(`/api/accounts/${encodeURIComponent(a.id)}`, { method: 'DELETE' }).catch(() => {});
            }
            for (const name of ['accounts', 'drafts', 'templates', 'messages']) {
                const snap = await getDocs(collection(db, 'users', user.uid, name));
                const batch = writeBatch(db);
                snap.docs.forEach((d) => batch.delete(d.ref));
                await batch.commit();
            }
            try {
                await deleteDoc(userRef);
            } catch { /* profile doc may already be gone */ }
            try {
                await deleteUser(user);
            } catch (err) {
                alert("Your data is deleted. Please sign in once more and retry to remove the login itself.");
            }
            await signOut(auth);
        } catch (err) {
            alert("Couldn't delete your account: " + err.message);
        }
    };

    if (firebaseConfigError) {
        return (<div className="min-h-screen bg-white dark:bg-slate-950 flex items-center justify-center p-6 text-center">
          <div className="max-w-md space-y-4">
            <p className="font-mono text-[11px] font-bold uppercase tracking-[0.3em] text-postal">Configuration error</p>
            <h1 className="text-2xl font-bold text-slate-900 dark:text-white">Mailroom closed</h1>
            <p className="text-sm text-slate-500">{firebaseConfigError}</p>
            <p className="text-xs text-slate-400">If you just deployed, set the variables and redeploy — this screen clears itself.</p>
          </div>
        </div>);
    }
    if (showPrivacy) {
        return <PrivacyPolicy onBack={() => togglePrivacy(false)}/>;
    }
    if (!user) {
        if (showLanding) {
            return <LandingPage onGetStarted={(mode) => {
                    if (mode)
                        setAuthMode(mode);
                    setShowLanding(false);
                }} onShowPrivacy={() => togglePrivacy(true)} isDarkMode={isDarkMode} onToggleTheme={() => setIsDarkMode(!isDarkMode)}/>;
        }
        return (<div className="min-h-screen bg-paper dark:bg-coal bg-grain flex items-center justify-center p-4 relative overflow-hidden transition-colors duration-300">
        <div className="absolute top-0 left-0 right-0 airmail-edge h-2"/>
        <div className="absolute bottom-0 left-0 right-0 airmail-edge h-2"/>
        
        <motion.div initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} className="max-w-md w-full bg-white dark:bg-slate-900 border border-stone-900/15 dark:border-slate-800 rounded-2xl p-8 text-center shadow-2xl relative z-10">
          <div className="absolute top-6 right-6">
            <button onClick={() => setIsDarkMode(!isDarkMode)} className="p-2 text-slate-400 hover:text-slate-900 dark:hover:text-white transition-colors" title={isDarkMode ? "Switch to Light Mode" : "Switch to Dark Mode"}>
              {isDarkMode ? <Sun size={20}/> : <Moon size={20}/>}
            </button>
          </div>

          <button onClick={() => setShowLanding(true)} className="absolute top-6 left-6 text-slate-400 dark:text-slate-500 hover:text-slate-900 dark:hover:text-white transition-colors" title="Back to Home">
            <ArrowLeft size={20}/>
          </button>

          <div className="w-20 h-20 rounded-2xl bg-stone-900 dark:bg-cream flex items-center justify-center mx-auto mb-6 shadow-xl">
            <Logo className="w-12 h-12"/>
          </div>
          
          <div className="stamp inline-block rotate-2 font-mono text-[9px] font-bold uppercase tracking-[0.25em] text-postal px-3 py-1.5 mb-5">
            Private post
          </div>

          <h1 className="text-5xl font-display text-stone-900 dark:text-white mb-2 uppercase tracking-wide">GNmail</h1>
          <p className="font-mono text-[10px] uppercase tracking-[0.25em] text-stone-500 dark:text-slate-400 mb-8">Every inbox · One desk</p>

          <form onSubmit={handleEmailAuth} className="space-y-4 text-left">
            <AnimatePresence mode="wait">
              {authMode === 'register' && (<motion.div initial={{ opacity: 0, height: 0 }} animate={{ opacity: 1, height: 'auto' }} exit={{ opacity: 0, height: 0 }} className="space-y-2">
                  <label className="text-xs font-semibold text-slate-500 uppercase ml-1">Full Name</label>
                  <div className="relative">
                    <User className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 dark:text-slate-500" size={18}/>
                    <input type="text" placeholder="John Doe" value={displayName} onChange={(e) => setDisplayName(e.target.value)} className="w-full bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-700 rounded-xl py-3 pl-10 pr-4 text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500/50 transition-all" required/>
                  </div>
                </motion.div>)}
            </AnimatePresence>

            <div className="space-y-2">
              <label className="text-xs font-semibold text-slate-500 uppercase ml-1">Email Address</label>
              <div className="relative">
                <AtSign className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 dark:text-slate-500" size={18}/>
                <input type="email" placeholder="name@example.com" value={email} onChange={(e) => setEmail(e.target.value)} className="w-full bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-700 rounded-xl py-3 pl-10 pr-4 text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500/50 transition-all" required/>
              </div>
            </div>

            {authMode !== 'forgot' && (<div className="space-y-2">
                <div className="flex justify-between items-center ml-1">
                  <label className="text-xs font-semibold text-slate-500 uppercase">Password</label>
                  {authMode === 'login' && (<button type="button" onClick={() => setAuthMode('forgot')} className="text-[10px] text-blue-600 dark:text-blue-500 hover:text-blue-700 dark:hover:text-blue-400 font-bold uppercase tracking-wider">
                      Forgot?
                    </button>)}
                </div>
                <div className="relative">
                  <Lock className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 dark:text-slate-500" size={18}/>
                  <input type="password" placeholder="••••••••" value={password} onChange={(e) => setPassword(e.target.value)} className="w-full bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-700 rounded-xl py-3 pl-10 pr-4 text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500/50 transition-all" required/>
                </div>
              </div>)}

            <button type="submit" disabled={isLoading} className="w-full bg-postal hover:bg-postal-deep text-white font-bold py-3 px-6 rounded-xl transition-all shadow-lg shadow-postal/25 flex items-center justify-center gap-2">
              {isLoading ? <Loader2 className="animate-spin" size={20}/> : (authMode === 'login' ? 'Sign In' : authMode === 'register' ? 'Create Account' : 'Reset Password')}
            </button>
          </form>

          {error && <p className="mt-4 text-xs text-red-500 dark:text-red-400 bg-red-500/10 p-3 rounded-lg border border-red-500/20">{error}</p>}
          {message && <p className="mt-4 text-xs text-green-500 dark:text-green-400 bg-green-500/10 p-3 rounded-lg border border-green-500/20">{message}</p>}

          <div className="mt-8 relative">
            <div className="absolute inset-0 flex items-center"><div className="w-full border-t border-slate-200 dark:border-slate-800"></div></div>
            <div className="relative flex justify-center text-xs uppercase"><span className="bg-white dark:bg-slate-900 px-2 text-slate-500 font-bold">Or continue with</span></div>
          </div>

          <button onClick={handleGoogleLogin} disabled={isLoading} className="mt-6 w-full bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-slate-900 dark:text-white font-semibold py-3 px-6 rounded-xl transition-all flex items-center justify-center gap-3 border border-slate-200 dark:border-slate-700">
            <img src="https://www.google.com/favicon.ico" className="w-5 h-5" alt="Google"/>
            Google
          </button>

          <div className="mt-8 text-sm text-slate-500">
            {authMode === 'login' ? (<>Don't have an account? <button onClick={() => setAuthMode('register')} className="text-blue-600 dark:text-blue-500 font-bold hover:underline">Sign up</button></>) : (<button onClick={() => setAuthMode('login')} className="flex items-center gap-2 mx-auto text-blue-600 dark:text-blue-500 font-bold hover:underline">
                <ArrowLeft size={14}/> Back to login
              </button>)}
          </div>

          <div className="mt-6">
            <button onClick={() => setShowPrivacy(true)} className="text-[10px] text-slate-600 hover:text-slate-400 uppercase font-bold tracking-widest transition-colors">
              Privacy Policy
            </button>
          </div>
        </motion.div>
      </div>);
    }
    if (user && ageGate !== 'verified') {
        if (ageGate === 'loading') {
            return (<div className="min-h-screen bg-white dark:bg-slate-950 flex items-center justify-center">
        <Loader2 className="animate-spin text-blue-600" size={32}/>
      </div>);
        }
        if (ageGate === 'timeout') {
            return (<div className="min-h-screen bg-white dark:bg-slate-950 flex items-center justify-center p-6 text-center">
        <div className="max-w-sm space-y-4">
          <p className="font-mono text-[11px] font-bold uppercase tracking-[0.3em] text-postal">Connection problem</p>
          <h1 className="text-xl font-bold text-slate-900 dark:text-white">Couldn't reach the server</h1>
          <p className="text-sm text-slate-500">Check your connection and try again.</p>
          <button onClick={() => window.location.reload()} className="bg-blue-600 hover:bg-blue-700 text-white font-bold py-2.5 px-8 rounded-xl transition-all">
            Retry
          </button>
        </div>
      </div>);
        }
        return <AgeGate user={user} onVerified={() => setAgeGate('verified')} onSignedOut={handleLogout}/>;
    }
    return (<div className="flex h-screen bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-200 overflow-hidden transition-colors duration-300">
      {/* Sidebar */}
      <AnimatePresence mode="wait">
        {isSidebarOpen && (<>
          <motion.div key="sidebar-backdrop" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onClick={() => setIsSidebarOpen(false)} className="fixed inset-0 bg-slate-950/50 backdrop-blur-sm z-20 lg:hidden"/>
          <motion.aside key="sidebar" initial={{ x: -300 }} animate={{ x: 0 }} exit={{ x: -300 }} onClick={(e) => {
                if (window.innerWidth < 1024 && e.target.closest('button'))
                    setIsSidebarOpen(false);
            }} className="fixed inset-y-0 left-0 lg:static w-72 max-w-[85vw] h-full border-r border-slate-200 dark:border-slate-800 flex flex-col bg-slate-50 dark:bg-slate-950 z-30 shadow-2xl lg:shadow-none">
            <div className="p-6 flex items-center justify-between">
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-xl flex items-center justify-center bg-slate-900 dark:bg-white/5 border border-slate-200 dark:border-white/10 shadow-lg shadow-blue-500/10">
                  <Logo className="w-6 h-6"/>
                </div>
                <span className="leading-none">
                  <span className="font-display text-xl tracking-tight uppercase text-slate-900 dark:text-white block">GNmail</span>
                  <span className="block font-mono text-[8px] uppercase tracking-[0.3em] text-slate-400 dark:text-slate-500 mt-1">Private post</span>
                </span>
              </div>
              <button onClick={() => setIsSidebarOpen(false)} className="lg:hidden text-slate-400 hover:text-slate-600 dark:hover:text-white">
                <X size={20}/>
              </button>
            </div>

            <div className="px-4 mb-6">
              <button onClick={() => setIsComposeOpen(true)} className="w-full bg-blue-600 hover:bg-blue-700 text-white font-medium py-3 px-4 rounded-xl flex items-center justify-center gap-2 transition-all shadow-lg shadow-blue-600/20">
                <Plus size={20}/>
                Compose
              </button>
            </div>

            <nav className="flex-1 px-2 space-y-1 overflow-y-auto custom-scrollbar">
              <div className="px-4 py-2 text-xs font-semibold text-slate-500 uppercase tracking-wider">Mailboxes</div>
              <NavItem icon={<Inbox size={18}/>} label="Inbox" active={activeFolder === 'inbox'} onClick={() => setActiveFolder('inbox')}/>
              <NavItem icon={<SendHorizontal size={18}/>} label="Outbox" active={activeFolder === 'outbox'} onClick={() => setActiveFolder('outbox')} badge={queuedCount}/>
              <NavItem icon={<Send size={18}/>} label="Sent" active={activeFolder === 'sent'} onClick={() => setActiveFolder('sent')}/>
              <NavItem icon={<FileText size={18}/>} label="Drafts" active={activeFolder === 'drafts'} onClick={() => setActiveFolder('drafts')}/>
              <NavItem icon={<Clock size={18}/>} label="Snoozed" active={activeFolder === 'snoozed'} onClick={() => setActiveFolder('snoozed')}/>
              <button onClick={() => setMoreOpen(!moreOpen)} className="w-full flex items-center gap-3 px-4 py-2.5 rounded-xl text-sm font-medium text-slate-500 dark:text-slate-400 hover:bg-slate-200 dark:hover:bg-slate-900 transition-all">
                <span className="text-slate-400 dark:text-slate-500">
                  <ChevronDown size={18} className={cn('transition-transform', !moreOpen && '-rotate-90')}/>
                </span>
                {moreOpen ? 'Less' : 'More'}
              </button>
              {moreOpen && (<>
                  <NavItem icon={<Trash2 size={18}/>} label="Trash" active={activeFolder === 'trash'} onClick={() => setActiveFolder('trash')}/>
                  <NavItem icon={<AlertCircle size={18}/>} label="Spam" active={activeFolder === 'spam'} onClick={() => setActiveFolder('spam')}/>
                  {foldersLoading && customFolders.length === 0 && (<div className="flex items-center gap-3 px-4 py-2.5 text-sm text-slate-400 dark:text-slate-500">
                      <Loader2 size={18} className="animate-spin"/>
                      Loading folders…
                    </div>)}
                  {foldersError && (<div className="px-4 py-2.5 text-sm text-slate-500">
                      {foldersError}{' '}
                      <button onClick={() => setFoldersNonce((n) => n + 1)} className="text-blue-600 dark:text-blue-400 font-bold hover:underline">
                        Retry
                      </button>
                    </div>)}
                  {customFolders.map((f) => (<NavItem key={f.id} icon={<Folder size={18}/>} label={f.label} title={f.path} active={activeFolder === f.id} onClick={() => setActiveFolder(f.id)}/>))}
                </>)}

              <div className="mt-8 px-4 py-2 text-xs font-semibold text-slate-500 uppercase tracking-wider">Deliverability</div>
              <NavItem icon={<ShieldCheck size={18} className="text-blue-500"/>} label="Deliverability Guide" onClick={() => setIsDeliverabilityGuideOpen(true)}/>
              {isAdmin && ADMIN_CONSOLE_URL && (<>
                <div className="mt-8 px-4 py-2 text-xs font-semibold text-slate-500 uppercase tracking-wider">Administration</div>
                <a href={ADMIN_CONSOLE_URL} target="_blank" rel="noreferrer" className="w-full flex items-center gap-3 px-4 py-2.5 rounded-xl text-sm font-medium transition-all group text-slate-500 dark:text-slate-400 hover:bg-slate-200 dark:hover:bg-slate-900 hover:text-slate-900 dark:hover:text-slate-200">
                  <span className="transition-colors flex-none text-slate-400 dark:text-slate-500 group-hover:text-slate-600 dark:group-hover:text-slate-300">
                    <ExternalLink size={18}/>
                  </span>
                  <span className="flex-1 text-left truncate">Admin Console</span>
                </a>
              </>)}

              <div className="mt-8 px-4 py-2 text-xs font-semibold text-slate-500 uppercase tracking-wider flex items-center justify-between">
                <span>Accounts ({accounts.length}/20)</span>
                <button onClick={() => setIsAccountManagerOpen(true)} className="text-blue-500 hover:text-blue-400">
                  <Plus size={14}/>
                </button>
              </div>
              <NavItem icon={<div className="w-2 h-2 rounded-full bg-slate-400"/>} label="All Accounts" active={selectedAccountId === 'all'} onClick={() => setSelectedAccountId('all')}/>
              {accounts.map(acc => (<NavItem key={acc.id} icon={<div className="w-2 h-2 rounded-full" style={{ backgroundColor: acc.color }}/>} label={acc.label || acc.email} active={selectedAccountId === acc.id} onClick={() => setSelectedAccountId(acc.id)}/>))}
            </nav>

            <div className="p-4 border-t border-slate-200 dark:border-slate-800">
              <div className="flex items-center gap-3 px-2 py-3">
                <img src={user.photoURL} className="w-10 h-10 rounded-full border border-slate-200 dark:border-slate-700" alt=""/>
                <div className="flex-1 min-w-0">
                  <p className="text-sm font-medium text-slate-900 dark:text-white truncate">{user.displayName}</p>
                  <p className="text-xs text-slate-500 truncate">{user.email}</p>
                </div>
                <button onClick={handleLogout} className="text-slate-500 hover:text-red-500 transition-colors" title="Sign out">
                  <LogOut size={18}/>
                </button>
              </div>
              <div className="flex items-center gap-2 px-2 pb-1">
                <button onClick={handleDownloadData} className="flex-1 text-[10px] font-bold uppercase tracking-wider text-slate-500 hover:text-blue-600 dark:hover:text-blue-400 border border-slate-200 dark:border-slate-800 hover:border-blue-500/50 rounded-lg py-2 transition-all" title="Download a copy of your data (NDPA access right)">
                  My data
                </button>
                <button onClick={handleDeleteAccount} className="flex-1 text-[10px] font-bold uppercase tracking-wider text-slate-500 hover:text-red-500 border border-slate-200 dark:border-slate-800 hover:border-red-500/50 rounded-lg py-2 transition-all" title="Delete your account and all data (NDPA erasure right)">
                  Delete account
                </button>
              </div>
            </div>
          </motion.aside>
          </>)}
      </AnimatePresence>

      {/* Main Content */}
      <main className="flex-1 flex flex-col min-w-0 bg-white dark:bg-slate-900/50">
        <header className="h-16 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between gap-2 px-3 sm:px-6 bg-white/80 dark:bg-slate-950/50 backdrop-blur-xl">
          <div className="flex items-center gap-2 sm:gap-4 flex-1 min-w-0">
            {!isSidebarOpen && (<button onClick={() => setIsSidebarOpen(true)} className="p-2 -ml-2 text-slate-400 hover:text-slate-600 dark:hover:text-white" aria-label="Open menu">
                <Menu size={20}/>
              </button>)}
            <div className="relative w-full sm:w-72 lg:w-96">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={18}/>
              <input type="text" placeholder="Search messages..." value={searchQuery} onChange={(e) => setSearchQuery(e.target.value)} className="w-full bg-slate-100 dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-full py-2 pl-10 pr-16 text-sm text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-blue-500/50 transition-all"/>
              <button onClick={() => setIsPaletteOpen(true)} title="Command palette (Ctrl+K)" className="absolute right-2 top-1/2 -translate-y-1/2 text-[10px] font-mono text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 border border-slate-200 dark:border-slate-700 hover:border-slate-400 rounded-md px-1.5 py-0.5 transition-colors">
                ⌃K
              </button>
            </div>
          </div>
          <div className="flex items-center gap-1 sm:gap-3 flex-none">
            <button onClick={() => setIsDarkMode(!isDarkMode)} className="p-2 text-slate-500 dark:text-slate-400 hover:text-blue-600 dark:hover:text-white hover:bg-slate-200 dark:hover:bg-slate-800 rounded-lg transition-all">
              {isDarkMode ? <Sun size={18}/> : <Moon size={18}/>}
            </button>
            <button className="p-2 text-slate-500 dark:text-slate-400 hover:text-blue-600 dark:hover:text-white hover:bg-slate-200 dark:hover:bg-slate-800 rounded-lg transition-all">
              <RefreshCw size={18}/>
            </button>
            <button onClick={() => setIsAccountManagerOpen(true)} className="p-2 text-slate-500 dark:text-slate-400 hover:text-blue-600 dark:hover:text-white hover:bg-slate-200 dark:hover:bg-slate-800 rounded-lg transition-all">
              <Settings size={18}/>
            </button>
          </div>
        </header>

        <div className="flex-1 overflow-hidden">
          <InboxView accountId={selectedAccountId} folder={activeFolder} searchQuery={searchQuery} accounts={accounts} onOpenDraft={(draft) => {
            setDraftToEdit(draft);
            setIsComposeOpen(true);
        }}/>
        </div>
      </main>

      {/* Modals */}
      <AnimatePresence>
        {isAccountManagerOpen && (<AccountManager accounts={accounts} onClose={() => setIsAccountManagerOpen(false)} user={user}/>)}
        {isComposeOpen && (<ComposeModal accounts={accounts} onClose={() => {
                setIsComposeOpen(false);
                setDraftToEdit(undefined);
            }} user={user} initialDraft={draftToEdit}/>)}
        {isDeliverabilityGuideOpen && (<DeliverabilityGuide onClose={() => setIsDeliverabilityGuideOpen(false)}/>)}
        {isPaletteOpen && (<CommandPalette open={isPaletteOpen} onClose={() => setIsPaletteOpen(false)} actions={paletteActions}/>)}
      </AnimatePresence>
    </div>);
}
function NavItem({ icon, label, active, onClick, badge, title }) {
    return (<button onClick={onClick} title={title} className={cn("w-full flex items-center gap-3 px-4 py-2.5 rounded-xl text-sm font-medium transition-all group", active
            ? "bg-blue-600/10 text-blue-600 dark:text-blue-500"
            : "text-slate-500 dark:text-slate-400 hover:bg-slate-200 dark:hover:bg-slate-900 hover:text-slate-900 dark:hover:text-slate-200")}>
      <span className={cn("transition-colors flex-none", active ? "text-blue-600 dark:text-blue-500" : "text-slate-400 dark:text-slate-500 group-hover:text-slate-600 dark:group-hover:text-slate-300")}>
        {icon}
      </span>
      <span className="flex-1 text-left truncate">{label}</span>
      {badge != null && badge > 0 && (<span className="flex-none text-[10px] font-bold bg-blue-600/10 text-blue-600 dark:text-blue-400 px-2 py-0.5 rounded-full">
          {badge}
        </span>)}
    </button>);
}
