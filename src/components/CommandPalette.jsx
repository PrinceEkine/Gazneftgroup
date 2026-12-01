import React, { useEffect, useMemo, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { Search } from 'lucide-react';
import { cn } from '../lib/utils';

export default function CommandPalette({ open, onClose, actions }) {
    const [query, setQuery] = useState('');
    const [index, setIndex] = useState(0);
    const inputRef = useRef(null);
    const filtered = useMemo(() => {
        const q = query.trim().toLowerCase();
        if (!q)
            return actions;
        return actions.filter((a) => `${a.label} ${a.keywords ?? ''}`.toLowerCase().includes(q));
    }, [actions, query]);

    useEffect(() => {
        if (open) {
            setQuery('');
            setIndex(0);
            setTimeout(() => inputRef.current?.focus(), 30);
        }
    }, [open ]);
    useEffect(() => setIndex(0), [query]);

    const run = (action) => {
        if (!action)
            return;
        onClose();
        action.run();
    };

    return (<AnimatePresence>
      {open && (<div onClick={onClose} className="fixed inset-0 z-[90] flex items-start justify-center p-4 pt-[15vh] bg-slate-950/60 backdrop-blur-sm">
          <motion.div initial={{ opacity: 0, scale: 0.97, y: -8 }} animate={{ opacity: 1, scale: 1, y: 0 }} exit={{ opacity: 0, scale: 0.97, y: -8 }} transition={{ duration: 0.15 }} onClick={(e) => e.stopPropagation()} className="w-full max-w-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 rounded-2xl shadow-2xl overflow-hidden">
            <div className="flex items-center gap-3 px-4 py-3 border-b border-slate-200 dark:border-slate-800">
              <Search size={18} className="text-slate-400 flex-none"/>
              <input ref={inputRef} type="text" placeholder="Type a command…" value={query} onChange={(e) => setQuery(e.target.value)} onKeyDown={(e) => {
            if (e.key === 'ArrowDown') {
                e.preventDefault();
                setIndex((i) => Math.min(i + 1, filtered.length - 1));
            }
            else if (e.key === 'ArrowUp') {
                e.preventDefault();
                setIndex((i) => Math.max(i - 1, 0));
            }
            else if (e.key === 'Enter') {
                run(filtered[index]);
            }
            else if (e.key === 'Escape') {
                onClose();
            }
        }} className="flex-1 bg-transparent border-none text-sm text-slate-900 dark:text-white placeholder:text-slate-400 focus:ring-0 focus:outline-none"/>
              <kbd className="text-[10px] font-mono text-slate-400 border border-slate-200 dark:border-slate-700 rounded px-1.5 py-0.5">esc</kbd>
            </div>
            <div className="max-h-80 overflow-y-auto custom-scrollbar p-2">
              {filtered.length === 0 && (<p className="px-3 py-6 text-sm text-center text-slate-400">No matching command.</p>)}
              {filtered.map((action, i) => (<button key={action.id} onMouseMove={() => setIndex(i)} onClick={() => run(action)} className={cn("w-full flex items-center justify-between gap-3 px-3 py-2.5 rounded-xl text-sm transition-colors", i === index ? "bg-blue-600/10 text-blue-600 dark:text-blue-400" : "text-slate-600 dark:text-slate-300")}>
                  <span className="font-medium truncate">{action.label}</span>
                  {action.hint && (<kbd className="text-[10px] font-mono text-slate-400 border border-slate-200 dark:border-slate-700 rounded px-1.5 py-0.5 flex-none">{action.hint}</kbd>)}
                </button>))}
            </div>
            <div className="px-4 py-2.5 border-t border-slate-200 dark:border-slate-800 flex items-center gap-4 text-[10px] uppercase tracking-widest text-slate-400">
              <span>↑↓ navigate</span>
              <span>↵ run</span>
            </div>
          </motion.div>
        </div>)}
    </AnimatePresence>);
}
