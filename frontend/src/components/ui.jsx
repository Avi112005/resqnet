import { useEffect, useState } from 'react';
import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth.jsx';
import CriticalAlert from './CriticalAlert.jsx';
import { fmtClock } from '../lib/format.js';

export function Logo({ size = 26 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 26 26" aria-hidden="true">
      <circle cx="13" cy="13" r="11.5" fill="none" stroke="#d7263d" strokeWidth="2" />
      <path d="M13 6v14M6 13h14" stroke="#fff" strokeWidth="3" />
      <circle cx="13" cy="13" r="2.4" fill="#d7263d" />
    </svg>
  );
}

function useClock() {
  const [now, setNow] = useState(Date.now());
  useEffect(() => { const t = setInterval(() => setNow(Date.now()), 15000); return () => clearInterval(t); }, []);
  return now;
}

// Command bar + page outlet for all signed-in screens. Waits for the reference data before showing a page.
export function Shell() {
  const { user, isAdmin, signOut, meta, metaError, reloadMeta } = useAuth();
  const nav = useNavigate();
  const now = useClock();
  const tabs = [['/', 'Dashboard'], ['/report', 'Report'], ['/incidents', 'Incidents'],
    ...(isAdmin ? [['/inventory', 'Inventory'], ['/allocations', 'Allocations'], ['/admin', 'Admin']] : [])];
  const aiUp = !!meta?.model;
  return (
    <>
      <header className="bar">
        <div className="word"><Logo />RESQNET</div>
        <nav className="tabs">
          {tabs.map(([to, label]) => <NavLink key={to} to={to} end={to === '/'}>{label}</NavLink>)}
        </nav>
        <div className="right">
          {meta && (aiUp
            ? <span className="live" title={meta.model.model}><i />LIVE</span>
            : <span className="live demo" title="The AI service is not reachable; new reports use the fallback rule"><i />AI OFFLINE</span>)}
          <span className="m hide-md">{fmtClock(now)}</span>
          <span className="hide-lg">{user.district} District EOC</span>
          <span className="chip" title={`${user.username} · ${isAdmin ? 'Administrator' : 'Field worker'}`}>{isAdmin ? 'AD' : 'FW'}</span>
          <button className="signout" onClick={() => nav('/change-password')}>Password</button>
          <button className="signout" onClick={() => { signOut(); nav('/login'); }}>Sign out</button>
        </div>
      </header>
      {meta && <CriticalAlert />}
      {metaError ? (
        <div className="page"><div className="err">{metaError.message}</div>
          <button className="btn ghost" onClick={reloadMeta}>Try again</button></div>
      ) : meta ? <Outlet /> : <Loading />}
    </>
  );
}

export function PageHead({ crumb, title, children, crumbMono }) {
  return (
    <div className="head">
      <div><div className={`cap crumb${crumbMono ? ' m' : ''}`}>{crumb}</div><h1>{title}</h1></div>
      {children}
    </div>
  );
}

// 20-cell gauge: filled cells = share of capacity
export function Gauge({ share, warn, over }) {
  const s = Number.isFinite(share) ? share : 0;
  const n = Math.round(Math.max(0, Math.min(1, s)) * 20);
  return (
    <div className={`gauge${over ? ' over' : warn ? ' warn' : ''}`}>
      {Array.from({ length: 20 }, (_, i) => <i key={i} className={i < n ? 'f' : ''} />)}
    </div>
  );
}

export function Loading({ text = 'Loading…' }) { return <div className="loading">{text}</div>; }

// Small data-loading hook: returns [data, error, reload]
export function useLoad(fn, deps = []) {
  const [state, setState] = useState({ data: null, error: null });
  const [tick, setTick] = useState(0);
  useEffect(() => {
    let live = true;
    fn().then((data) => live && setState({ data, error: null }), (error) => live && setState((s) => ({ data: s.data, error })));
    return () => { live = false; };
  }, [...deps, tick]); // eslint-disable-line react-hooks/exhaustive-deps
  return [state.data, state.error, () => setTick((t) => t + 1)];
}

export function ErrorBox({ error }) { return error ? <div className="err">{error.message || String(error)}</div> : null; }

/** share = available / total; 0 when there is no stock at all */
export const shareOf = (r) => (r.totalQuantity > 0 ? r.availableQuantity / r.totalQuantity : 0);
