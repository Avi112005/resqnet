import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/index.js';
import { fmtNum, fmtTime, incidentCode } from '../lib/format.js';

const POLL_MS = 15000;

function beep() {
  try {
    const ctx = new (window.AudioContext || window.webkitAudioContext)();
    [0, 0.25].forEach((at) => {
      const o = ctx.createOscillator(), g = ctx.createGain();
      o.frequency.value = 880; o.connect(g); g.connect(ctx.destination);
      g.gain.setValueAtTime(0.15, ctx.currentTime + at); g.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + at + 0.2);
      o.start(ctx.currentTime + at); o.stop(ctx.currentTime + at + 0.2);
    });
    setTimeout(() => ctx.close(), 800);
  } catch { /* sound is optional */ }
}

/**
 * Watches the active queue and raises a banner (with a short beep) when an incident becomes P1 —
 * a new critical report, or an existing one upgraded to P1 after an update. Shown on every page.
 */
export default function CriticalAlert() {
  const seen = useRef(null); // ids already known to be P1
  const [alerts, setAlerts] = useState([]);

  useEffect(() => {
    let live = true;
    const check = async () => {
      try {
        const list = await api.listIncidents({ status: 'ACTIVE' });
        if (!live) return;
        const p1 = list.filter((i) => i.priority === 'P1');
        if (seen.current === null) { seen.current = new Set(p1.map((i) => i.id)); return; } // first load: no alert
        const fresh = p1.filter((i) => !seen.current.has(i.id));
        if (fresh.length) {
          fresh.forEach((i) => seen.current.add(i.id));
          setAlerts((a) => [...fresh.map((i) => ({ ...i, seenAt: Date.now() })), ...a].slice(0, 3));
          beep();
        }
        // forget incidents that left P1 so they alert again if they come back
        const now = new Set(p1.map((i) => i.id));
        seen.current.forEach((id) => { if (!now.has(id)) seen.current.delete(id); });
      } catch { /* the page itself shows connection errors */ }
    };
    check();
    const t = setInterval(check, POLL_MS);
    return () => { live = false; clearInterval(t); };
  }, []);

  useEffect(() => {
    const base = document.title.replace(/^\(\d+\) New P1 · /, '');
    document.title = alerts.length ? `(${alerts.length}) New P1 · ${base}` : base;
  }, [alerts]);

  const dismiss = (id) => setAlerts((a) => a.filter((x) => x.id !== id));
  return alerts.map((i) => (
    <div key={i.id} className="alert-p1" role="alert">
      <b>NEW P1 · CRITICAL</b>
      <span className="grow">{i.disasterType} — {i.location} · {fmtNum(i.peopleAffected)} people · {incidentCode(i.id)} · {fmtTime(i.updatedAt || i.createdAt)}</span>
      <Link to={`/incidents/${i.id}`} onClick={() => dismiss(i.id)}>View</Link>
      <button onClick={() => dismiss(i.id)}>Dismiss</button>
    </div>
  ));
}
