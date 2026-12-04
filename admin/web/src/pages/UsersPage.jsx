import { Search } from "lucide-react";
import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api } from "../lib/api";

/**
 * Cursor-paginated user browser. "Load more" walks Firebase Auth's pageToken
 * cursor, so memory and latency stay constant regardless of total user count.
 * Exact-email lookup covers the "find this specific user" admin workflow.
 */
export default function UsersPage() {
  const [users, setUsers] = useState([]);
  const [nextPageToken, setNextPageToken] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [query, setQuery] = useState("");
  const [searchResult, setSearchResult] = useState(null);

  async function loadPage(token) {
    setBusy(true);
    setError(null);
    try {
      const page = await api.listUsers(token);
      setUsers((existing) => (token ? [...existing, ...page.users] : page.users));
      setNextPageToken(page.nextPageToken);
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }

  useEffect(() => {
    loadPage();
  }, []);

  async function handleSearch(event) {
    event.preventDefault();
    if (!query.trim()) {
      setSearchResult(null);
      return;
    }
    try {
      const { user } = await api.lookupByEmail(query.trim());
      setSearchResult(user);
    } catch {
      setSearchResult("none");
    }
  }

  const rows = searchResult && searchResult !== "none" ? [searchResult] : users;

  return (
    <div className="space-y-6">
      <div className="flex items-end justify-between gap-4 flex-wrap">
        <div>
          <p className="font-mono text-[11px] font-bold uppercase tracking-[0.3em] text-postal mb-2">
            Registry
          </p>
          <h2 className="font-display text-4xl uppercase tracking-wide">
            Users{" "}
            <span className="font-mono text-sm text-stone-400 tracking-normal">
              {users.length.toLocaleString()} loaded
            </span>
          </h2>
        </div>
        <form onSubmit={handleSearch} className="flex items-center gap-2">
          <input
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              if (!e.target.value) setSearchResult(null);
            }}
            placeholder="Find by exact email…"
            className="rounded-lg border border-stone-900/15 bg-white px-3 py-2 text-sm w-64 focus:outline-none focus:ring-2 focus:ring-postal/50"
          />
          <button
            type="submit"
            className="rounded-lg bg-stone-900 p-2.5 text-cream hover:bg-stone-800 transition-colors"
            aria-label="Search"
          >
            <Search size={16} />
          </button>
        </form>
      </div>

      {error && <p className="text-sm text-postal-deep">{error}</p>}
      {searchResult === "none" && (
        <p className="text-sm text-stone-500">No user with that email.</p>
      )}

      <div className="rounded-xl border border-stone-900/10 bg-white overflow-hidden">
        <table className="w-full text-sm">
          <thead className="bg-parchment/60 text-left">
            <tr>
              <th className="px-4 py-2.5 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">User</th>
              <th className="px-4 py-2.5 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Status</th>
              <th className="px-4 py-2.5 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Created</th>
              <th className="px-4 py-2.5 font-mono text-[10px] font-bold uppercase tracking-[0.2em] text-stone-400">Last sign-in</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((user) => (
              <tr key={user.uid} className="border-t border-stone-900/5 hover:bg-paper">
                <td className="px-4 py-2.5">
                  <Link to={`/users/${user.uid}`} className="font-medium text-postal-deep hover:underline">
                    {user.email ?? user.uid}
                  </Link>
                  {user.displayName && (
                    <span className="text-stone-400 ml-2">{user.displayName}</span>
                  )}
                  {user.isAdmin && (
                    <span className="ml-2 font-mono text-[9px] font-bold uppercase tracking-[0.15em] text-amber-700 bg-amber-100 px-1.5 py-0.5 rounded">
                      admin
                    </span>
                  )}
                </td>
                <td className="px-4 py-2.5">
                  {user.disabled ? (
                    <span className="stamp inline-block font-mono text-[9px] font-bold uppercase tracking-[0.2em] text-postal px-2 py-0.5 -rotate-2">
                      Disabled
                    </span>
                  ) : (
                    <span className="stamp inline-block font-mono text-[9px] font-bold uppercase tracking-[0.2em] text-emerald-700 px-2 py-0.5 rotate-1">
                      Active
                    </span>
                  )}
                </td>
                <td className="px-4 py-2.5 text-stone-500 tabular-nums">
                  {user.createdAt ? new Date(user.createdAt).toLocaleDateString() : "—"}
                </td>
                <td className="px-4 py-2.5 text-stone-500 tabular-nums">
                  {user.lastSignInAt ? new Date(user.lastSignInAt).toLocaleDateString() : "—"}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {!searchResult && nextPageToken && (
        <button
          onClick={() => loadPage(nextPageToken)}
          disabled={busy}
          className="rounded-lg bg-stone-900 px-4 py-2 text-sm font-semibold text-cream hover:bg-stone-800 transition-colors disabled:opacity-50"
        >
          {busy ? "Loading…" : "Load more"}
        </button>
      )}
    </div>
  );
}
