import { ArrowLeft } from "lucide-react";
import { useCallback, useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api } from "../lib/api";

export default function UserDetailPage() {
  const { uid = "" } = useParams();
  const navigate = useNavigate();
  const [detail, setDetail] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [handle, setHandle] = useState("");

  const refresh = useCallback(() => {
    api.getUser(uid).then(setDetail).catch((e) => setError(e.message));
  }, [uid]);

  useEffect(refresh, [refresh]);

  async function run(action, confirmText) {
    if (confirmText && !window.confirm(confirmText)) return;
    setBusy(true);
    setError(null);
    try {
      await action();
      refresh();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }

  if (error && !detail) return <p className="text-sm text-postal-deep">{error}</p>;
  if (!detail) return <p className="font-mono text-xs uppercase tracking-[0.25em] text-stone-400 animate-pulse">Pulling the file…</p>;

  const { user, usage } = detail;

  return (
    <div className="space-y-6 max-w-3xl">
      <Link to="/users" className="inline-flex items-center gap-1 text-sm font-semibold text-postal-deep hover:underline">
        <ArrowLeft size={14} /> All users
      </Link>

      <div className="rounded-xl border border-stone-900/10 bg-white overflow-hidden">
        <div className="airmail-edge h-1.5" />
        <div className="p-6 space-y-4">
          <div className="flex items-start justify-between gap-4 flex-wrap">
            <div>
              <h2 className="text-xl font-bold break-all">{user.email ?? user.uid}</h2>
              <p className="text-sm text-stone-500 mt-1">
                {user.displayName ?? "No display name"} · <span className="font-mono text-xs">{user.uid}</span>
              </p>
              <p className="mt-3 flex items-center gap-3">
                {user.disabled ? (
                  <span className="stamp inline-block font-mono text-[9px] font-bold uppercase tracking-[0.2em] text-postal px-2 py-0.5 -rotate-2">
                    Disabled
                  </span>
                ) : (
                  <span className="stamp inline-block font-mono text-[9px] font-bold uppercase tracking-[0.2em] text-emerald-700 px-2 py-0.5 rotate-1">
                    Active
                  </span>
                )}
                {user.isAdmin && (
                  <span className="font-mono text-[9px] font-bold uppercase tracking-[0.15em] text-amber-700 bg-amber-100 px-1.5 py-0.5 rounded">
                    Administrator
                  </span>
                )}
              </p>
            </div>
            <div className="flex gap-2 flex-wrap">
              {user.disabled ? (
                <ActionButton onClick={() => run(() => api.enableUser(user.uid))} disabled={busy}>
                  Enable
                </ActionButton>
              ) : (
                <ActionButton
                  onClick={() =>
                    run(
                      () => api.disableUser(user.uid),
                      `Disable ${user.email}? They will be signed out everywhere immediately.`
                    )
                  }
                  disabled={busy}
                >
                  Disable
                </ActionButton>
              )}
              <ActionButton
                onClick={() =>
                  run(
                    () => api.setAdmin(user.uid, !user.isAdmin),
                    user.isAdmin
                      ? `Revoke admin from ${user.email}?`
                      : `Grant FULL admin access to ${user.email}?`
                  )
                }
                disabled={busy}
              >
                {user.isAdmin ? "Revoke admin" : "Make admin"}
              </ActionButton>
              <ActionButton
                danger
                disabled={busy}
                onClick={() =>
                  run(async () => {
                    await api.deleteUser(user.uid);
                    navigate("/users");
                  }, `PERMANENTLY delete ${user.email} and ALL their data (accounts, cached mail, templates, drafts)? This cannot be undone.`)
                }
              >
                Delete user
              </ActionButton>
            </div>
          </div>
          {error && <p className="text-sm text-postal-deep">{error}</p>}

          <dl className="grid grid-cols-2 sm:grid-cols-4 gap-4 border-t border-stone-900/10 pt-4">
            <Stat label="Linked accounts" value={usage.linkedAccounts.length} />
            <Stat label="Cached messages" value={usage.cachedMessages} />
            <Stat label="Templates" value={usage.templates} />
            <Stat label="Drafts" value={usage.drafts} />
          </dl>
        </div>
      </div>

      <section className="rounded-xl border border-stone-900/10 bg-white p-4 space-y-3">
        <h3 className="font-mono text-[11px] font-bold uppercase tracking-[0.25em] text-stone-400">
          Native mailbox
        </h3>
        {usage.linkedAccounts.some((a) => a.provider === "gnmail") ? (
          <div className="flex items-center justify-between gap-3 flex-wrap">
            <p className="text-sm font-mono">
              {usage.linkedAccounts.find((a) => a.provider === "gnmail").email}
            </p>
            <ActionButton
              danger
              disabled={busy}
              onClick={() =>
                run(
                  () => api.deprovisionGnmail(usage.linkedAccounts.find((a) => a.provider === "gnmail").email.split("@")[0]),
                  "Decommission this native mailbox? The handle becomes available again."
                )
              }
            >
              Decommission
            </ActionButton>
          </div>
        ) : (
          <div className="flex gap-2 flex-wrap">
            <input
              value={handle}
              onChange={(e) => setHandle(e.target.value.toLowerCase().trim())}
              placeholder="handle (3–30 chars, a–z 0–9 .)"
              className="flex-1 min-w-40 rounded-lg border border-stone-900/15 bg-paper px-3 py-1.5 text-sm focus:outline-none focus:ring-2 focus:ring-postal/50"
            />
            <ActionButton
              primary
              disabled={busy || handle.length < 3}
              onClick={() =>
                run(() => api.provisionGnmail(user.uid, handle), `Create a native mailbox "${handle}" for ${user.email}?`)
              }
            >
              Provision mailbox
            </ActionButton>
          </div>
        )}
        <p className="text-xs text-stone-500">
          Requires the GNmail mail server to be configured — otherwise provisioning reports it plainly.
        </p>
      </section>

      <section className="rounded-xl border border-stone-900/10 bg-white overflow-hidden">
        <h3 className="px-4 py-3 font-mono text-[11px] font-bold uppercase tracking-[0.25em] text-stone-400 border-b border-stone-900/10">
          Linked email accounts
        </h3>
        <table className="w-full text-sm">
          <thead className="bg-parchment/60 text-left">
            <tr>
              <th className="px-4 py-2 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Address</th>
              <th className="px-4 py-2 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Provider</th>
              <th className="px-4 py-2 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Auth</th>
              <th className="px-4 py-2 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Last synced</th>
            </tr>
          </thead>
          <tbody>
            {usage.linkedAccounts.length === 0 && (
              <tr>
                <td colSpan={4} className="px-4 py-6 text-center text-stone-400">
                  No linked email accounts.
                </td>
              </tr>
            )}
            {usage.linkedAccounts.map((account) => (
              <tr key={account.id} className="border-t border-stone-900/5 hover:bg-paper">
                <td className="px-4 py-2">{account.email}</td>
                <td className="px-4 py-2 capitalize">{account.provider}</td>
                <td className="px-4 py-2 font-mono text-xs">{account.authType}</td>
                <td className="px-4 py-2 text-stone-500 tabular-nums">
                  {account.lastSynced ? new Date(account.lastSynced).toLocaleString() : "Never"}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
    </div>
  );
}

function ActionButton({
  children,
  onClick,
  disabled,
  danger,
  primary,
}) {
  return (
    <button
      onClick={onClick}
      disabled={disabled}
      className={`rounded-lg px-3 py-1.5 text-sm font-semibold disabled:opacity-50 transition-colors ${
        danger
          ? "bg-postal text-white hover:bg-postal-deep"
          : primary
            ? "bg-stone-900 text-cream hover:bg-stone-800"
            : "border border-stone-900/15 bg-white hover:bg-paper"
      }`}
    >
      {children}
    </button>
  );
}

function Stat({ label, value }) {
  return (
    <div>
      <dt className="font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">{label}</dt>
      <dd className="font-display text-3xl mt-1 tracking-wide">{value.toLocaleString()}</dd>
    </div>
  );
}
