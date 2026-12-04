import { onIdTokenChanged, signOut } from "firebase/auth";
import { ExternalLink, LayoutDashboard, LogOut, ShieldCheck, Users } from "lucide-react";
import { useEffect, useState } from "react";
import { Link, Navigate, Route, Routes, useLocation } from "react-router-dom";
import { auth } from "./lib/firebase";
import DashboardPage from "./pages/DashboardPage";
import LoginPage from "./pages/LoginPage";
import UserDetailPage from "./pages/UserDetailPage";
import UsersPage from "./pages/UsersPage";

/**
 * Auth gate: a session is only "admin" when the ID token carries the
 * admin=true custom claim. Anyone else — even a valid GNmail user — sees the
 * access-denied screen. (The API enforces the same claim server-side; this
 * gate is UX, not security.)
 */
export default function App() {
  const [user, setUser] = useState(undefined);
  const [isAdmin, setIsAdmin] = useState(false);

  useEffect(() => {
    return onIdTokenChanged(auth, async (nextUser) => {
      if (!nextUser) {
        setUser(null);
        setIsAdmin(false);
        return;
      }
      const token = await nextUser.getIdTokenResult();
      setUser(nextUser);
      setIsAdmin(token.claims.admin === true);
    });
  }, []);

  if (user === undefined) {
    return (
      <Centered>
        <p className="font-mono text-xs uppercase tracking-[0.3em] text-stone-400 animate-pulse">
          Opening the ledger…
        </p>
      </Centered>
    );
  }
  if (!user) {
    return <LoginPage />;
  }
  if (!isAdmin) {
    return (
      <Centered>
        <div className="text-center space-y-4 max-w-sm">
          <div className="stamp inline-block -rotate-3 font-mono text-[10px] font-bold uppercase tracking-[0.25em] text-postal px-4 py-2">
            Denied
          </div>
          <p className="font-display text-3xl uppercase">Not on the list</p>
          <p className="text-sm text-stone-500">
            {user.email} is not an administrator of GNmail.
          </p>
          <button
            onClick={() => signOut(auth)}
            className="text-sm font-semibold text-postal hover:underline"
          >
            Sign out
          </button>
        </div>
      </Centered>
    );
  }

  return (
    <div className="min-h-screen flex">
      <Sidebar email={user.email ?? ""} />
      <main className="flex-1 p-6 sm:p-8 overflow-x-auto">
        <Routes>
          <Route path="/" element={<DashboardPage />} />
          <Route path="/users" element={<UsersPage />} />
          <Route path="/users/:uid" element={<UserDetailPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
    </div>
  );
}

function Sidebar({ email }) {
  const { pathname } = useLocation();
  const linkClass = (active) =>
    `flex items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium border-l-2 transition-colors ${
      active
        ? "bg-cream/10 text-cream border-postal"
        : "text-cream/60 hover:text-cream hover:bg-cream/5 border-transparent"
    }`;

  return (
    <aside className="w-60 shrink-0 bg-[#1c1917] text-cream/70 p-4 flex flex-col min-h-screen">
      <div className="flex items-center gap-3 mb-2 px-1">
        <span className="w-10 h-10 rounded-lg bg-postal flex items-center justify-center flex-none">
          <ShieldCheck size={20} className="text-white" />
        </span>
        <span className="leading-none">
          <span className="font-display text-xl tracking-wide text-cream uppercase block">
            GNmail
          </span>
          <span className="block font-mono text-[8px] uppercase tracking-[0.3em] text-cream/40 mt-1">
            Admin · Back office
          </span>
        </span>
      </div>
      <div className="airmail-edge-dark h-1.5 rounded-full my-4 opacity-80" />
      <p className="px-3 mb-2 font-mono text-[10px] font-bold uppercase tracking-[0.25em] text-cream/30">
        Ledger
      </p>
      <nav className="space-y-1 flex-1">
        <Link to="/" className={linkClass(pathname === "/")}>
          <LayoutDashboard size={16} /> Dashboard
        </Link>
        <Link to="/users" className={linkClass(pathname.startsWith("/users"))}>
          <Users size={16} /> Users
        </Link>
      </nav>
      <p className="px-3 mb-2 font-mono text-[10px] text-cream/30 truncate" title={email}>
        {email}
      </p>
      <a
        href={import.meta.env.VITE_GNMAIL_URL ?? "https://gazneftgroup.netlify.app"}
        target="_blank"
        rel="noreferrer"
        className="flex items-center gap-3 rounded-lg px-3 py-2 text-sm text-cream/60 hover:text-cream hover:bg-cream/5 transition-colors"
      >
        <ExternalLink size={16} /> Back to GNmail
      </a>
      <button
        onClick={() => signOut(auth)}
        className="flex items-center gap-3 rounded-lg px-3 py-2 text-sm text-cream/60 hover:text-cream hover:bg-cream/5 transition-colors"
      >
        <LogOut size={16} /> Sign out
      </button>
    </aside>
  );
}

function Centered({ children }) {
  return <div className="min-h-screen flex items-center justify-center bg-grain px-4">{children}</div>;
}
