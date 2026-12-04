import { useEffect, useState } from "react";
import { api } from "../lib/api";

export default function DashboardPage() {
  const [metrics, setMetrics] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    api.metrics().then(setMetrics).catch((e) => setError(e.message));
  }, []);

  if (error) return <p className="text-postal-deep text-sm">{error}</p>;
  if (!metrics) return <p className="font-mono text-xs uppercase tracking-[0.25em] text-stone-400 animate-pulse">Tallying…</p>;

  return (
    <div className="space-y-8 max-w-4xl">
      <div>
        <p className="font-mono text-[11px] font-bold uppercase tracking-[0.3em] text-postal mb-2">
          Overview
        </p>
        <h2 className="font-display text-4xl uppercase tracking-wide">Dashboard</h2>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <StatCard label="Registered users" value={metrics.totalUsers.toLocaleString()} />
        <StatCard label="Actions on record" value={metrics.recentAdminActions.length.toLocaleString()} />
      </div>

      <section>
        <h3 className="font-mono text-[11px] font-bold uppercase tracking-[0.25em] text-stone-400 mb-3">
          Recent admin actions
        </h3>
        <div className="rounded-xl border border-stone-900/10 bg-white overflow-hidden">
          <table className="w-full text-sm">
            <thead className="bg-parchment/60 text-left">
              <tr>
                <th className="px-4 py-2.5 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Action</th>
                <th className="px-4 py-2.5 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Target user</th>
                <th className="px-4 py-2.5 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">By</th>
                <th className="px-4 py-2.5 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">When</th>
              </tr>
            </thead>
            <tbody>
              {metrics.recentAdminActions.length === 0 && (
                <tr>
                  <td colSpan={4} className="px-4 py-6 text-center text-stone-400">
                    No admin actions recorded yet.
                  </td>
                </tr>
              )}
              {metrics.recentAdminActions.map((entry) => (
                <tr key={entry.id} className="border-t border-stone-900/5 hover:bg-paper">
                  <td className="px-4 py-2.5 font-mono text-xs text-postal-deep">{entry.action}</td>
                  <td className="px-4 py-2.5 font-mono text-xs text-stone-500">{entry.targetUid}</td>
                  <td className="px-4 py-2.5">{entry.actorEmail}</td>
                  <td className="px-4 py-2.5 text-stone-500 tabular-nums">
                    {entry.at ? new Date(entry.at).toLocaleString() : "—"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}

function StatCard({ label, value }) {
  return (
    <div className="rounded-xl border border-stone-900/10 bg-white p-5 overflow-hidden">
      <div className="airmail-edge h-1 rounded-full mb-4 opacity-70" />
      <p className="font-mono text-[10px] font-bold uppercase tracking-[0.25em] text-stone-400">{label}</p>
      <p className="font-display text-5xl mt-1 tracking-wide">{value}</p>
    </div>
  );
}
