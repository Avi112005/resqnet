import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { api } from './api/index.js';

const KEY = 'resqnet-session';
const AuthCtx = createContext(null);

function restore() {
  try {
    const s = JSON.parse(sessionStorage.getItem(KEY));
    if (s?.token) { api.setSession(s); return s; }
  } catch { /* ignore */ }
  return null;
}
function store(s) { try { sessionStorage.setItem(KEY, JSON.stringify(s)); } catch { /* ignore */ } }

/**
 * Signed-in user plus the reference data from GET /api/meta (disaster types, severities with multipliers,
 * districts with risk scores and map positions, and the AI model's details).
 */
export function AuthProvider({ children }) {
  const [session, setSession] = useState(restore);
  const [meta, setMeta] = useState(null);
  const [metaError, setMetaError] = useState(null);
  const user = session?.user ?? null;
  const ready = !!user && !user.mustChangePassword;

  const signOut = useCallback(() => {
    api.setSession(null);
    try { sessionStorage.removeItem(KEY); } catch { /* ignore */ }
    setSession(null); setMeta(null);
  }, []);
  useEffect(() => api.onUnauthorized(signOut), [signOut]);

  const reloadMeta = useCallback(() => api.meta().then((m) => { setMeta(m); setMetaError(null); }, setMetaError), []);
  useEffect(() => { if (ready) reloadMeta(); }, [ready, reloadMeta]);

  const signIn = async (form) => {
    const res = await api.login(form);
    api.setSession(res);
    store(res);
    setSession(res);
    return res.user;
  };
  // Changing the password revokes every earlier token, so the response carries a new one.
  const changePassword = async (current, next) => {
    const res = await api.changePassword(current, next);
    api.setSession(res);
    store(res);
    setSession(res);
    return res.user;
  };
  return (
    <AuthCtx.Provider value={{ user, isAdmin: user?.role === 'ADMIN', signIn, signOut, changePassword, meta, metaError, reloadMeta }}>
      {children}
    </AuthCtx.Provider>
  );
}

export const useAuth = () => useContext(AuthCtx);

// Route guard: signed-in users only; `admin` restricts to administrators (role-based access).
// Accounts with a temporary password are sent to the change-password screen first.
export function Protected({ admin, children }) {
  const { user } = useAuth();
  const loc = useLocation();
  if (!user) return <Navigate to="/login" replace state={{ from: loc.pathname }} />;
  if (user.mustChangePassword) return <Navigate to="/change-password" replace />;
  if (admin && user.role !== 'ADMIN') return <Navigate to="/" replace />;
  return children;
}
