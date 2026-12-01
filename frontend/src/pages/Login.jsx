import { useState } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth.jsx';
import { Logo } from '../components/ui.jsx';

export default function Login() {
  const { user, signIn } = useAuth();
  const nav = useNavigate();
  const loc = useLocation();
  const [role, setRole] = useState('ADMIN');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  if (user) return <Navigate to={user.mustChangePassword ? '/change-password' : '/'} replace />;

  const submit = async (e) => {
    e.preventDefault();
    setError(null); setBusy(true);
    try {
      const u = await signIn({ username, password, role });
      if (u.mustChangePassword) nav('/change-password', { replace: true });
      else nav(u.role === 'ADMIN' ? (loc.state?.from || '/') : '/report', { replace: true });
    } catch (err) { setError(err.message); } finally { setBusy(false); }
  };

  return (
    <div className="split">
      <div className="hero">
        <svg className="topo" viewBox="0 0 736 800" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
          <g fill="none" stroke="#3a4049" strokeWidth="1.2">
            <path d="M-20 620 C 120 560, 220 650, 360 590 S 600 520, 760 580" />
            <path d="M-20 660 C 130 600, 230 690, 370 630 S 610 560, 760 620" />
            <path d="M-20 700 C 140 640, 240 730, 380 670 S 620 600, 760 660" />
            <path d="M-20 740 C 150 680, 250 770, 390 710 S 630 640, 760 700" />
            <path d="M-20 580 C 110 520, 210 610, 350 550 S 590 480, 760 540" />
            <path d="M-20 540 C 100 480, 200 570, 340 510 S 580 440, 760 500" />
            <ellipse cx="560" cy="210" rx="120" ry="70" /><ellipse cx="560" cy="210" rx="170" ry="105" />
            <ellipse cx="560" cy="210" rx="220" ry="140" /><ellipse cx="560" cy="210" rx="270" ry="178" />
            <ellipse cx="560" cy="210" rx="70" ry="38" />
          </g>
          <circle cx="560" cy="210" r="7" fill="#d7263d" /><circle cx="560" cy="210" r="18" fill="none" stroke="#d7263d" strokeWidth="1.5" />
          <circle cx="470" cy="330" r="5" fill="#e8963a" /><circle cx="650" cy="300" r="5" fill="#2a9d8f" />
        </svg>
        <div className="word"><Logo size={30} />RESQNET</div>
        <h2>Every minute counts.<br /><em>Prioritise</em> what matters.</h2>
        <p>AI-assisted disaster response and resource allocation for district emergency operations.</p>
        <div className="stats">
          <div><b>P1 · P2 · P3</b><span>AI priority levels</span></div>
          <div><b>Random Forest</b><span>AI model</span></div>
          <div><b>24 × 7</b><span>Operations</span></div>
        </div>
      </div>

      <form className="form" onSubmit={submit}>
        <div className="cap">Secure sign-in</div>
        <h1>Welcome back</h1>
        <div className="sub">Sign in to the District Emergency Operations Centre.</div>
        {error && <div className="err">{error}</div>}
        <div className="f"><label className="lbl" htmlFor="u">Username</label>
          <input id="u" className="inp" autoComplete="username" value={username} onChange={(e) => setUsername(e.target.value)} required /></div>
        <div className="f"><label className="lbl" htmlFor="p">Password</label>
          <input id="p" className="inp" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required /></div>
        <div className="f"><span className="lbl">Sign in as</span>
          <div className="seg" style={{ gridTemplateColumns: '1fr 1fr' }}>
            {[['ADMIN', 'Administrator'], ['FIELD_WORKER', 'Field worker']].map(([r, l]) =>
              <button type="button" key={r} className={role === r ? 'on' : ''} onClick={() => setRole(r)}>{l}</button>)}
          </div></div>
        <button className="btn red" disabled={busy}>{busy ? 'Signing in…' : 'Sign in →'}</button>
        <div className="foot">
          <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true"><rect x="2" y="6" width="10" height="7" fill="#6d6a63" /><path d="M4 6V4a3 3 0 0 1 6 0v2" stroke="#6d6a63" strokeWidth="1.6" fill="none" /></svg>
          JWT-secured session · role-based access
        </div>
        <div className="demo-note">
          B.Tech project demo (ITM Vocational University). The AI model is trained on a synthetic dataset,
          so this system is for demonstration only and not for real emergency use.
        </div>
      </form>
    </div>
  );
}
