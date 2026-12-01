import React, { useEffect, useState } from 'react';
import { AnimatePresence, MotionConfig, motion, useMotionValue, useScroll, useSpring, useTransform } from 'motion/react';
import { Sun, Moon, Mail, ShieldCheck, Lock, Smartphone, ArrowRight, ArrowUpRight, CheckCircle2, Sparkles, Inbox, Send, FileText, Trash2, Clock, Globe } from 'lucide-react';
import { cn } from '../lib/utils';
import { Logo } from './Logo';

const TICKER_ITEMS = [
    'No ads', 'No tracking', 'OAuth + IMAP', 'AES-256 draft sharing', 'Web + Android', 'One inbox, zero clutter',
];

const PREVIEW_MAIL = [
    { from: 'Sarah Miller', subject: 'Project update — Q2 goals', time: '10:24', unread: true },
    { from: 'GitHub', subject: '[Security] Alert for repository…', time: '09:15', unread: false },
    { from: 'Stripe', subject: 'Your weekly payout is on its way', time: 'YDA', unread: false },
    { from: 'Framer', subject: 'New features are here', time: 'APR 7', unread: false },
    { from: 'Slack', subject: '3 unread messages in #general', time: 'APR 6', unread: false },
];

// Extra letters that slide into the sorting desk every few seconds.
const EXTRA_FEED = [
    { from: 'Netlify', subject: 'Deploy succeeded: gazneftgroup', unread: true },
    { from: 'Mama Nkechi', subject: 'Sunday rice — come early o', unread: true },
    { from: 'HR', subject: 'Your leave request was approved', unread: true },
    { from: 'GitHub', subject: 'PrinceEkine pushed to main', unread: true },
];

const lagosClock = new Intl.DateTimeFormat('en-GB', {
    hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false, timeZone: 'Africa/Lagos',
});
const lagosShort = new Intl.DateTimeFormat('en-GB', {
    hour: '2-digit', minute: '2-digit', hour12: false, timeZone: 'Africa/Lagos',
});

export default function LandingPage({ onGetStarted, onShowPrivacy, isDarkMode, onToggleTheme }) {
    const [clock, setClock] = useState(() => lagosClock.format(new Date()));
    const [feed, setFeed] = useState(PREVIEW_MAIL);
    const { scrollYProgress } = useScroll();
    const scrollScale = useSpring(scrollYProgress, { stiffness: 140, damping: 30 });
    const tiltX = useMotionValue(0.5);
    const tiltY = useMotionValue(0.5);
    const deskRotateX = useSpring(useTransform(tiltY, [0, 1], [3.5, -3.5]), { stiffness: 160, damping: 22 });
    const deskRotateY = useSpring(useTransform(tiltX, [0, 1], [-3.5, 3.5]), { stiffness: 160, damping: 22 });

    useEffect(() => {
        const id = setInterval(() => setClock(lagosClock.format(new Date())), 1000);
        return () => clearInterval(id);
    }, []);

    // Live sorting desk: a new letter slides in every few seconds.
    useEffect(() => {
        if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
        let i = 0;
        const id = setInterval(() => {
            if (document.hidden) return;
            const next = EXTRA_FEED[i % EXTRA_FEED.length];
            i += 1;
            setFeed((prev) => [{ ...next, time: lagosShort.format(new Date()) }, ...prev].slice(0, 5));
        }, 4500);
        return () => clearInterval(id);
    }, []);

    return (<MotionConfig reducedMotion="user"><div className="scroll-smooth min-h-screen bg-paper text-stone-900 dark:bg-coal dark:text-cream selection:bg-postal selection:text-white overflow-x-hidden transition-colors duration-300">
      <motion.div style={{ scaleX: scrollScale }} className="fixed top-0 left-0 right-0 h-[3px] origin-left z-[60] bg-postal" aria-hidden="true"/>
      {/* Registration bar */}
      <div className="bg-stone-900 dark:bg-black text-cream/90 font-mono text-[10px] sm:text-[11px] uppercase tracking-[0.2em]">
        <div className="max-w-7xl mx-auto px-6 h-9 flex items-center justify-between gap-4">
          <span className="truncate">Private post — Est. 2026</span>
          <span className="hidden sm:inline tabular-nums">Lagos {clock} WAT</span>
          <span className="text-postal font-bold">● No ads</span>
        </div>
      </div>

      {/* Navigation */}
      <nav className="sticky top-0 z-50 border-b border-stone-900/10 dark:border-cream/10 bg-paper/90 dark:bg-coal/90 backdrop-blur-md">
        <div className="max-w-7xl mx-auto px-6 h-[72px] flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 bg-stone-900 dark:bg-cream rounded-lg flex items-center justify-center">
              <Logo className="w-7 h-7"/>
            </div>
            <div className="leading-none">
              <span className="font-display text-[22px] tracking-wide uppercase">GNmail</span>
              <span className="block font-mono text-[9px] uppercase tracking-[0.3em] text-stone-500 dark:text-cream/50 mt-1">By Gazneftgroup</span>
            </div>
          </div>

          <div className="hidden md:flex items-center gap-8">
            <NavLink href="#desk">The desk</NavLink>
            <NavLink href="#ai">Assistant</NavLink>
            <NavLink href="#security">Security</NavLink>
            <NavLink href="#android">Android</NavLink>
          </div>

          <div className="flex items-center gap-2 sm:gap-3">
            <button onClick={onToggleTheme} className="p-2 text-stone-500 dark:text-cream/60 hover:text-stone-900 dark:hover:text-cream transition-colors" title={isDarkMode ? 'Switch to Light Mode' : 'Switch to Dark Mode'} aria-label={isDarkMode ? 'Switch to Light Mode' : 'Switch to Dark Mode'}>
              {isDarkMode ? <Sun size={18}/> : <Moon size={18}/>}
            </button>
            <button onClick={() => onGetStarted('login')} className="hidden sm:block px-3 py-2 font-mono text-xs font-bold uppercase tracking-[0.15em] text-stone-600 dark:text-cream/70 hover:text-stone-900 dark:hover:text-cream transition-colors">
              Login
            </button>
            <button onClick={() => onGetStarted('register')} className="group bg-stone-900 hover:bg-stone-800 dark:bg-cream dark:hover:bg-white text-cream dark:text-stone-900 font-bold py-2.5 px-4 sm:px-5 rounded-lg transition-all text-sm flex items-center gap-2">
              Get started
              <ArrowRight size={16} className="group-hover:translate-x-0.5 transition-transform"/>
            </button>
          </div>
        </div>
      </nav>

      {/* Hero */}
      <header className="relative bg-grain border-b border-stone-900/10 dark:border-cream/10 overflow-hidden">
        <div aria-hidden="true" className="pointer-events-none absolute -right-28 -top-28 hidden lg:block w-[440px] h-[440px] rounded-full border-2 border-dashed border-stone-900/10 dark:border-cream/10 animate-postmark"/>
        <div aria-hidden="true" className="pointer-events-none absolute -right-16 -top-16 hidden lg:block w-[300px] h-[300px] rounded-full border border-stone-900/10 dark:border-cream/10"/>
        <div aria-hidden="true" className="pointer-events-none absolute -left-32 bottom-10 hidden lg:block w-[260px] h-[260px] rounded-full border border-dashed border-postal/20 animate-postmark"/>
        <div className="max-w-7xl mx-auto px-6 pt-16 pb-20 md:pt-24 md:pb-28 grid grid-cols-1 lg:grid-cols-12 gap-12 lg:gap-8 items-center relative">
          <motion.div initial={{ opacity: 0, y: 24 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.6 }} className="lg:col-span-7">
            <motion.div initial={{ opacity: 0, scale: 1.7, rotate: -10 }} animate={{ opacity: 1, scale: 1, rotate: -2 }} transition={{ type: 'spring', stiffness: 260, damping: 17, delay: 0.15 }} className="stamp inline-block font-mono text-[10px] sm:text-[11px] font-bold uppercase tracking-[0.25em] text-postal px-4 py-2 mb-8">
              First-class mail · Web + Android
            </motion.div>
            <motion.h1 initial="hidden" animate="show" variants={{ show: { transition: { staggerChildren: 0.14, delayChildren: 0.25 } } }} className="font-display uppercase leading-[0.92] tracking-tight text-[clamp(3.5rem,9vw,7.5rem)]">
              <motion.span variants={{ hidden: { opacity: 0, y: 48 }, show: { opacity: 1, y: 0, transition: { duration: 0.7, ease: [0.22, 1, 0.36, 1] } } }} className="block">Every inbox.</motion.span>
              <motion.span variants={{ hidden: { opacity: 0, y: 48 }, show: { opacity: 1, y: 0, transition: { duration: 0.7, ease: [0.22, 1, 0.36, 1] } } }} className="block text-outline">One desk.</motion.span>
            </motion.h1>
            <p className="mt-8 max-w-xl text-base md:text-lg text-stone-600 dark:text-cream/70 leading-relaxed font-medium">
              Gmail, Outlook and any IMAP mailbox in a single fast reader.
              No ads, no tracking, no data mining — a post office, not an ad network.
            </p>
            <div className="mt-10 flex flex-col sm:flex-row gap-3">
              <button onClick={() => onGetStarted('register')} className="group bg-postal hover:bg-postal-deep text-white font-bold py-4 px-8 rounded-lg transition-all shadow-lg shadow-postal/25 flex items-center justify-center gap-2">
                Open your inbox
                <ArrowRight size={18} className="group-hover:translate-x-1 transition-transform"/>
              </button>
              <a href="#desk" className="border border-stone-900/20 dark:border-cream/20 hover:border-stone-900 dark:hover:border-cream font-bold py-4 px-8 rounded-lg transition-all flex items-center justify-center gap-2">
                See the desk
              </a>
            </div>
            <p className="mt-8 font-mono text-[11px] uppercase tracking-[0.2em] text-stone-500 dark:text-cream/50">
              Free for teams · No card · Set up in 2 minutes
            </p>
          </motion.div>

          {/* Sorting desk card */}
          <motion.div initial={{ opacity: 0, y: 40 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.7, delay: 0.15 }} className="lg:col-span-5" style={{ perspective: 1000 }}>
            <motion.div
              style={{ rotateX: deskRotateX, rotateY: deskRotateY, transformStyle: 'preserve-3d' }}
              onMouseMove={(e) => {
                const r = e.currentTarget.getBoundingClientRect();
                tiltX.set((e.clientX - r.left) / r.width);
                tiltY.set((e.clientY - r.top) / r.height);
              }}
              onMouseLeave={() => { tiltX.set(0.5); tiltY.set(0.5); }}
            >
            <div className="bg-white dark:bg-white/[0.04] border border-stone-900/15 dark:border-cream/15 rounded-xl overflow-hidden shadow-2xl shadow-stone-900/10">
              <div className="airmail-edge h-2.5"/>
              <div className="flex items-center justify-between px-5 py-3 border-b border-stone-900/10 dark:border-cream/10">
                <span className="font-mono text-[10px] font-bold uppercase tracking-[0.25em] text-stone-500 dark:text-cream/50">Sorting desk — Live</span>
                <span className="flex items-center gap-1.5 font-mono text-[10px] font-bold uppercase tracking-widest text-green-700 dark:text-green-400">
                  <span className="w-1.5 h-1.5 rounded-full bg-green-500 animate-pulse"/> 3 accounts
                </span>
              </div>
              <div className="divide-y divide-stone-900/10 dark:divide-cream/10">
                <AnimatePresence initial={false}>
                  {feed.map((mail) => (<motion.div key={`${mail.from}-${mail.subject}`} layout initial={{ opacity: 0, y: -14 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }} transition={{ duration: 0.35, ease: 'easeOut' }} className={cn('px-5 py-3.5 flex items-center gap-3', mail.unread && 'bg-postal/[0.06] dark:bg-postal/[0.08]')}>
                    <span className={cn('w-1.5 h-1.5 rounded-full flex-none', mail.unread ? 'bg-postal' : 'bg-stone-300 dark:bg-cream/20')}/>
                    <div className="flex-1 min-w-0">
                      <div className="flex items-baseline justify-between gap-3">
                        <span className={cn('text-[13px] truncate', mail.unread ? 'font-bold' : 'font-medium text-stone-600 dark:text-cream/70')}>{mail.from}</span>
                        <span className="font-mono text-[10px] text-stone-400 dark:text-cream/40 flex-none">{mail.time}</span>
                      </div>
                      <p className="text-xs text-stone-500 dark:text-cream/50 truncate mt-0.5">{mail.subject}</p>
                    </div>
                  </motion.div>))}
                </AnimatePresence>
              </div>
              <div className="flex items-center justify-between px-5 py-3 border-t border-stone-900/10 dark:border-cream/10">
                <span className="font-mono text-[10px] uppercase tracking-[0.2em] text-stone-400 dark:text-cream/40 tabular-nums">{feed.filter((m) => m.unread).length} unread · All accounts</span>
                <span className="stamp font-mono text-[9px] font-bold uppercase tracking-[0.2em] text-green-700 dark:text-green-400 px-2 py-0.5 rotate-2">0 trackers</span>
              </div>
            </div>
            </motion.div>
          </motion.div>
        </div>

        {/* Ticker */}
        <div className="border-t border-stone-900/10 dark:border-cream/10 overflow-hidden" aria-hidden="true">
          <div className="flex w-max animate-ticker hover:[animation-play-state:paused]">
            {[0, 1].map((copy) => (<div key={copy} className="flex items-center">
                {TICKER_ITEMS.concat(TICKER_ITEMS).map((item, i) => (<span key={i} className="flex items-center font-mono text-[11px] font-bold uppercase tracking-[0.25em] text-stone-500 dark:text-cream/50 whitespace-nowrap">
                    <span className="px-6 py-3">{item}</span>
                    <span className="text-postal">—</span>
                  </span>))}
              </div>))}
          </div>
        </div>
        <div className="airmail-edge h-2"/>
      </header>

      {/* 01 — The desk */}
      <section id="desk" className="py-24 md:py-32 px-6 scroll-mt-20">
        <div className="max-w-7xl mx-auto">
          <SectionHead index="01" title="The desk" blurb="Everything a heavy mail day needs, filed where you can reach it."/>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-x-12">
            <DeskRow n="01" title="Multi-account sync" text="Gmail, Outlook and any IMAP/SMTP mailbox land in one reader. Reply from the right address without switching tabs."/>
            <DeskRow n="02" title="Deliverability check" text="A spam-risk score before you hit send — dodgy words, shouty caps and suspicious links flagged with fixes."/>
            <DeskRow n="03" title="AI summaries & replies" text="Long thread? Get the gist in two sentences and three draft replies. You pick what the assistant reads."/>
            <DeskRow n="04" title="PIN-protected draft sharing" text="Hand a draft to a teammate with a short PIN. AES-256 on your device; the PIN travels by word of mouth."/>
            <DeskRow n="05" title="Composer with templates" text="A proper rich-text composer, reusable templates, attachments with a blocklist warning before providers bounce them."/>
            <DeskRow n="06" title="Android companion" text="The same desk in your pocket. Mail is cached on-device, so the inbox opens with no signal."/>
          </div>
        </div>
      </section>

      {/* 02 — Assistant */}
      <section id="ai" className="py-24 md:py-32 px-6 bg-parchment/60 dark:bg-white/[0.02] border-y border-stone-900/10 dark:border-cream/10 scroll-mt-20">
        <div className="max-w-7xl mx-auto grid grid-cols-1 lg:grid-cols-2 gap-12 lg:gap-16 items-center">
          <div>
            <SectionHead index="02" title="An assistant that reads only what you hand it" blurb="Summaries, replies and priority flags for the thread in front of you — never a trawl of your archive, never for ads."/>
            <ul className="mt-4 space-y-4">
              {['Two-sentence summaries of long threads', 'Three context-aware reply drafts', 'Priority flags: urgent, normal, low'].map((line, i) => (<motion.li key={line} initial={{ opacity: 0, x: -16 }} whileInView={{ opacity: 1, x: 0 }} viewport={{ once: true, margin: '-60px' }} transition={{ duration: 0.45, delay: i * 0.08 }} className="flex items-center gap-3 font-medium">
                  <span className="font-mono text-postal font-bold">→</span>
                  <span>{line}</span>
                </motion.li>))}
            </ul>
          </div>
          <div className="bg-white dark:bg-white/[0.04] border border-stone-900/15 dark:border-cream/15 rounded-xl overflow-hidden shadow-xl shadow-stone-900/5">
            <div className="airmail-edge h-2"/>
            <div className="p-6">
              <div className="flex items-center gap-3 mb-5">
                <span className="w-8 h-8 rounded-lg bg-postal/10 border border-postal/30 flex items-center justify-center">
                  <Sparkles size={14} className="text-postal"/>
                </span>
                <span className="font-mono text-[11px] font-bold uppercase tracking-[0.2em]">Desk assistant</span>
              </div>
              <div className="border-l-2 border-postal pl-4 mb-5">
                <p className="font-mono text-[10px] uppercase tracking-[0.2em] text-stone-400 dark:text-cream/40 mb-1">Summary</p>
                <p className="text-sm leading-relaxed italic text-stone-700 dark:text-cream/80">
                  “Q3 timeline agreed — October 15th launch. Marketing budget still needs sign-off by Friday.”
                </p>
              </div>
              <div className="flex flex-wrap gap-2">
                {['Sounds good — approved', 'I’ll check the budget', 'Can we move it to Monday?'].map((reply) => (<span key={reply} className="px-3 py-1.5 border border-stone-900/15 dark:border-cream/20 rounded-full text-xs font-medium hover:border-postal hover:text-postal transition-colors cursor-default">
                    {reply}
                  </span>))}
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* 03 — Security */}
      <section id="security" className="py-24 md:py-32 px-6 scroll-mt-20">
        <div className="max-w-7xl mx-auto grid grid-cols-1 lg:grid-cols-2 gap-12 lg:gap-16 items-center">
          <div>
            <SectionHead index="03" title="Built like a post office, not an ad network" blurb="The business is the mailbox — so there is no reason to read your mail for any other purpose."/>
            <div className="mt-4 space-y-7">
              <SecurityItem title="Modern sign-in" text="Google and Microsoft connect over OAuth 2.0. No GNmail password can open your provider account."/>
              <SecurityItem title="No ads, no tracking" text="Mail is never scanned for advertising. There are no trackers on this page to prove the point."/>
              <SecurityItem title="Encrypted in transit & at rest" text="TLS on the wire and encrypted storage underneath, with per-user access rules on every record."/>
            </div>
          </div>
          <div className="bg-stone-900 dark:bg-black text-cream rounded-xl overflow-hidden">
            <div className="airmail-edge h-2"/>
            <div className="p-8">
              <p className="font-mono text-[11px] font-bold uppercase tracking-[0.25em] text-cream/50 mb-6">Office standards</p>
              <div className="space-y-3">
                {[['TLS 1.2+ on every hop', 'ENFORCED'], ['OAuth 2.0 for Google + Microsoft', 'ENFORCED'], ['SPF · DKIM · DMARC ready', 'GUIDED'], ['Per-user Firestore rules', 'ENFORCED']].map(([label, badge]) => (<div key={label} className="flex items-center justify-between gap-4 py-3 border-b border-cream/10 last:border-0">
                    <span className="text-sm font-medium flex items-center gap-3">
                      <CheckCircle2 size={16} className="text-green-400 flex-none"/>
                      {label}
                    </span>
                    <span className="font-mono text-[9px] font-bold tracking-[0.2em] text-cream/40">{badge}</span>
                  </div>))}
              </div>
              <div className="stamp inline-block mt-6 -rotate-2 font-mono text-[10px] font-bold uppercase tracking-[0.25em] text-cream/80 px-4 py-2">
                Audited against our own claims
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* 04 — Android */}
      <section id="android" className="py-24 md:py-32 px-6 bg-parchment/60 dark:bg-white/[0.02] border-y border-stone-900/10 dark:border-cream/10 scroll-mt-20">
        <div className="max-w-7xl mx-auto grid grid-cols-1 lg:grid-cols-2 gap-12 lg:gap-16 items-center">
          <div>
            <SectionHead index="04" title="The same desk, in your pocket" blurb="Sign in with the same GNmail account and your mailboxes are already there. Nothing to set up twice."/>
            <ul className="mt-4 space-y-4">
              {['Inbox cached on-device — readable with no signal', 'Background sync across every linked mailbox', 'Open PIN-protected drafts shared from the web'].map((line, i) => (<motion.li key={line} initial={{ opacity: 0, x: -16 }} whileInView={{ opacity: 1, x: 0 }} viewport={{ once: true, margin: '-60px' }} transition={{ duration: 0.45, delay: i * 0.08 }} className="flex items-center gap-3 font-medium">
                  <span className="font-mono text-postal font-bold">→</span>
                  <span>{line}</span>
                </motion.li>))}
            </ul>
            <p className="mt-8 font-mono text-[11px] uppercase tracking-[0.2em] text-stone-500 dark:text-cream/50">
              Coming to Google Play · Early builds for Gazneftgroup teams
            </p>
          </div>
          <div className="flex justify-center">
            <div className="w-[280px] rounded-[2.5rem] border-[6px] border-stone-900 dark:border-cream/80 bg-paper dark:bg-coal shadow-2xl p-5 pt-10 relative animate-float">
              <div className="absolute top-3 left-1/2 -translate-x-1/2 w-20 h-1.5 rounded-full bg-stone-900 dark:bg-cream/80"/>
              <div className="bg-white dark:bg-white/[0.04] rounded-3xl border border-stone-900/10 dark:border-cream/15 overflow-hidden">
                <div className="airmail-edge h-1.5"/>
                <div className="p-6 text-center">
                  <div className="mx-auto w-14 h-14 rounded-xl bg-stone-900 dark:bg-cream flex items-center justify-center mb-4">
                    <Logo className="w-9 h-9"/>
                  </div>
                  <p className="font-display text-xl uppercase leading-none mb-1">Welcome back</p>
                  <p className="font-mono text-[9px] uppercase tracking-[0.2em] text-stone-500 dark:text-cream/50 mb-5">Sign in to your desk</p>
                  <div className="text-left space-y-2.5">
                    <div className="h-10 rounded-lg bg-paper dark:bg-white/[0.05] border border-stone-900/10 dark:border-cream/15 flex items-center px-3 gap-2">
                      <Mail size={12} className="text-stone-400"/>
                      <div className="h-2 w-24 rounded bg-stone-300 dark:bg-cream/20"/>
                    </div>
                    <div className="h-10 rounded-lg bg-paper dark:bg-white/[0.05] border border-stone-900/10 dark:border-cream/15 flex items-center px-3 gap-2">
                      <Lock size={12} className="text-stone-400"/>
                      <div className="h-2 w-16 rounded bg-stone-300 dark:bg-cream/20"/>
                    </div>
                    <div className="h-10 rounded-lg bg-postal flex items-center justify-center text-white text-xs font-bold">Sign in</div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Counter */}
      <section className="py-24 md:py-32 px-6">
        <div className="max-w-5xl mx-auto bg-white dark:bg-white/[0.04] border border-stone-900/15 dark:border-cream/15 rounded-2xl overflow-hidden bg-grain">
          <div className="airmail-edge h-2.5"/>
          <div className="px-6 py-16 md:py-20 text-center">
            <p className="font-mono text-[11px] font-bold uppercase tracking-[0.3em] text-postal mb-6">Now serving</p>
            <h2 className="font-display uppercase leading-[0.92] tracking-tight text-[clamp(2.75rem,7vw,5.5rem)]">
              Ready when<br/>you are.
            </h2>
            <p className="mt-6 text-stone-600 dark:text-cream/70 font-medium max-w-md mx-auto">
              Free for teams. Bring your own mailboxes — keep your addresses, lose the tab-switching.
            </p>
            <button onClick={() => onGetStarted('register')} className="group mt-10 bg-postal hover:bg-postal-deep text-white font-bold py-4 px-10 rounded-lg transition-all shadow-xl shadow-postal/25 inline-flex items-center gap-2 text-lg">
              Claim your desk
              <ArrowRight size={20} className="group-hover:translate-x-1 transition-transform"/>
            </button>
            <p className="mt-5 font-mono text-[11px] uppercase tracking-[0.2em] text-stone-500 dark:text-cream/50">No card · Cancel by leaving</p>
          </div>
          <div className="airmail-edge h-2.5"/>
        </div>
      </section>

      {/* Footer */}
      <footer className="border-t border-stone-900/10 dark:border-cream/10">
        <div className="airmail-edge h-2"/>
        <div className="max-w-7xl mx-auto px-6 pt-16 pb-10">
          <div className="grid grid-cols-1 md:grid-cols-12 gap-10">
            <div className="md:col-span-6">
              <p className="font-display uppercase leading-none text-[clamp(3rem,8vw,5.5rem)] text-outline select-none" aria-hidden="true">GNmail</p>
              <p className="mt-4 text-sm text-stone-500 dark:text-cream/50 max-w-sm leading-relaxed">
                Private mail by Gazneftgroup. One desk for every account, on the web and on Android.
              </p>
            </div>
            <div className="md:col-span-3">
              <h4 className="font-mono text-[11px] font-bold uppercase tracking-[0.25em] mb-5 text-stone-500 dark:text-cream/50">Desk</h4>
              <ul className="space-y-3 text-sm font-medium">
                <li><a href="#desk" className="hover:text-postal transition-colors">The desk</a></li>
                <li><a href="#ai" className="hover:text-postal transition-colors">Assistant</a></li>
                <li><a href="#security" className="hover:text-postal transition-colors">Security</a></li>
                <li><a href="#android" className="hover:text-postal transition-colors">Android app</a></li>
              </ul>
            </div>
            <div className="md:col-span-3">
              <h4 className="font-mono text-[11px] font-bold uppercase tracking-[0.25em] mb-5 text-stone-500 dark:text-cream/50">Office</h4>
              <ul className="space-y-3 text-sm font-medium">
                <li>
                  <a href="/?page=privacy" onClick={(e) => { e.preventDefault(); onShowPrivacy(); }} className="hover:text-postal transition-colors inline-flex items-center gap-1">
                    Privacy policy <ArrowUpRight size={14}/>
                  </a>
                </li>
                <li className="flex items-center gap-2 text-stone-400 dark:text-cream/40">
                  <Globe size={14}/> English (US)
                </li>
              </ul>
            </div>
          </div>
          <div className="perforation my-10 text-stone-900 dark:text-cream"/>
          <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3 font-mono text-[10px] uppercase tracking-[0.2em] text-stone-400 dark:text-cream/40">
            <p>© 2026 Gazneftgroup · All rights reserved</p>
            <p>Set in Anton, Inter & JetBrains Mono</p>
          </div>
        </div>
      </footer>
    </div></MotionConfig>);
}
function NavLink({ href, children }) {
    return (<a href={href} className="font-mono text-[11px] font-bold uppercase tracking-[0.2em] text-stone-500 dark:text-cream/60 hover:text-postal transition-colors">
      {children}
    </a>);
}
function SectionHead({ index, title, blurb }) {
    return (<motion.div initial={{ opacity: 0, y: 28 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true, margin: '-80px' }} transition={{ duration: 0.6, ease: [0.22, 1, 0.36, 1] }} className="mb-12">
      <p className="font-mono text-[11px] font-bold uppercase tracking-[0.3em] text-postal mb-4">{index} — Filed under</p>
      <h2 className="font-display uppercase leading-[0.95] tracking-tight text-4xl md:text-6xl mb-5">{title}</h2>
      <p className="text-stone-600 dark:text-cream/70 font-medium max-w-xl leading-relaxed">{blurb}</p>
      <div className="perforation mt-8 text-stone-900 dark:text-cream"/>
    </motion.div>);
}
function DeskRow({ n, title, text }) {
    return (<motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true, margin: '-40px' }} transition={{ duration: 0.5, delay: ((parseInt(n, 10) - 1) % 2) * 0.1 }} className="group flex gap-5 py-7 border-b border-stone-900/10 dark:border-cream/10">
      <span className="font-mono text-xs font-bold text-stone-400 dark:text-cream/30 pt-1 group-hover:text-postal transition-colors">{n}</span>
      <div>
        <h3 className="text-lg font-bold mb-1.5 group-hover:text-postal transition-colors">{title}</h3>
        <p className="text-sm text-stone-600 dark:text-cream/60 leading-relaxed">{text}</p>
      </div>
    </motion.div>);
}
function SecurityItem({ title, text }) {
    return (<motion.div initial={{ opacity: 0, y: 20 }} whileInView={{ opacity: 1, y: 0 }} viewport={{ once: true, margin: '-40px' }} transition={{ duration: 0.5 }} className="flex gap-4">
      <div className="mt-0.5"><ShieldCheck size={20} className="text-postal"/></div>
      <div>
        <h4 className="font-bold mb-1">{title}</h4>
        <p className="text-sm text-stone-600 dark:text-cream/60 leading-relaxed">{text}</p>
      </div>
    </motion.div>);
}
