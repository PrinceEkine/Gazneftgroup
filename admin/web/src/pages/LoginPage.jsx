import { signInWithEmailAndPassword } from "firebase/auth";
import { useState } from "react";
import { auth } from "../lib/firebase";

export default function LoginPage() {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  async function handleSubmit(event) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await signInWithEmailAndPassword(auth, email.trim(), password);
    } catch {
      setError("Invalid credentials.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="min-h-screen flex items-center justify-center bg-grain px-4">
      <form
        onSubmit={handleSubmit}
        className="w-full max-w-sm rounded-2xl bg-white shadow-xl border border-stone-900/10 overflow-hidden"
      >
        <div className="airmail-edge h-2" />
        <div className="p-8 space-y-4">
          <div className="stamp inline-block rotate-2 font-mono text-[9px] font-bold uppercase tracking-[0.25em] text-postal px-3 py-1.5">
            Restricted
          </div>
          <div>
            <h1 className="font-display text-4xl uppercase tracking-wide">GNmail Admin</h1>
            <p className="font-mono text-[10px] uppercase tracking-[0.25em] text-stone-400 mt-2">
              Back office · Authorized staff only
            </p>
          </div>
          <input
            type="email"
            required
            placeholder="Email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="w-full rounded-lg border border-stone-200 bg-paper px-3 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-postal/50"
          />
          <input
            type="password"
            required
            placeholder="Password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="w-full rounded-lg border border-stone-200 bg-paper px-3 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-postal/50"
          />
          {error && (
            <p className="text-sm text-postal-deep bg-postal/5 border border-postal/30 rounded-lg px-3 py-2">
              {error}
            </p>
          )}
          <button
            type="submit"
            disabled={busy}
            className="w-full rounded-lg bg-postal py-2.5 text-sm font-bold text-white hover:bg-postal-deep transition-colors disabled:opacity-50"
          >
            {busy ? "Signing in…" : "Sign in"}
          </button>
          <p className="font-mono text-[10px] uppercase tracking-[0.2em] text-stone-400 text-center">
            Every action here is logged
          </p>
        </div>
      </form>
    </div>
  );
}
