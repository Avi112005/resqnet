import { useState } from 'react';
import { Link, Navigate, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth.jsx';
import { Logo } from '../components/ui.jsx';

// Change your own password. Required at first sign-in and after an administrator resets the password.
export default function ChangePassword() {
  const { user, changePassword, signOut } = useAuth();
  const nav = useNavigate();
  const [form, setForm] = useState({ current: '', next: '', repeat: '' });
  const [error, setError] = useState(null);
  const [done, setDone] = useState(false);
  const [busy, setBusy] = useState(false);
  if (!user) return <Navigate to="/login" replace />;
  const forced = user.mustChangePassword;

  const submit = async (e) => {
    e.preventDefault();
    setError(null);
    if (form.next !== form.repeat) { setError('The two new passwords do not match.'); return; }
    setBusy(true);
    try { await changePassword(form.current, form.next); setDone(true); setForm({ current: '', next: '', repeat: '' }); }
    catch (err) { setError(err.message); } finally { setBusy(false); }
  };
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  return (
    <div style={{ minHeight: '100vh', display: 'grid', placeItems: 'center', padding: 16 }}>
      <form className="panel" style={{ width: '100%', maxWidth: 440 }} onSubmit={submit}>
        <div className="bar" style={{ position: 'static' }}><div className="word"><Logo />RESQNET</div></div>
        <div className="pb" style={{ padding: '22px 24px' }}>
          <div className="cap">{user.username}</div>
          <h1 className="d" style={{ fontSize: 26, fontWeight: 600, margin: '2px 0 6px' }}>{forced ? 'Choose your password' : 'Change password'}</h1>
          <p className="muted" style={{ marginBottom: 18, fontSize: 13.5 }}>
            {forced ? 'Your account has a temporary password. Choose your own before continuing.' : 'At least 8 characters, different from the current one.'}
          </p>
          {error && <div className="err">{error}</div>}
          {done && <div className="ok">Password changed.</div>}
          <div className="f"><label className="lbl" htmlFor="cp">Current password</label>
            <input id="cp" className="inp" type="password" autoComplete="current-password" required value={form.current} onChange={set('current')} /></div>
          <div className="f"><label className="lbl" htmlFor="np">New password</label>
            <input id="np" className="inp" type="password" autoComplete="new-password" required minLength={8} maxLength={72} value={form.next} onChange={set('next')} /></div>
          <div className="f"><label className="lbl" htmlFor="rp">Repeat new password</label>
            <input id="rp" className="inp" type="password" autoComplete="new-password" required minLength={8} maxLength={72} value={form.repeat} onChange={set('repeat')} /></div>
          <div style={{ display: 'flex', gap: 10, marginTop: 6 }}>
            {done && !user.mustChangePassword
              ? <button type="button" className="btn red" onClick={() => nav('/')}>Continue →</button>
              : <button className="btn red" disabled={busy}>{busy ? 'Saving…' : 'Save password'}</button>}
            {forced
              ? <button type="button" className="btn ghost" onClick={() => { signOut(); nav('/login'); }}>Sign out</button>
              : <Link className="btn ghost" to="/">Cancel</Link>}
          </div>
        </div>
      </form>
    </div>
  );
}
