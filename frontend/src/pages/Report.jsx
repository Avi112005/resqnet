import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/index.js';
import { useAuth } from '../auth.jsx';
import { PageHead } from '../components/ui.jsx';
import { isFallback, PRIORITY_COLOR, PRIORITY_NAME, SEVERITY_COLOR, TYPE_LABEL } from '../lib/domain.js';
import { fmtDateTime, fmtNum, incidentCode } from '../lib/format.js';

export default function Report() {
  const { user, isAdmin, meta } = useAuth();
  const blank = () => ({ district: meta.districts.some((d) => d.name === user.district) ? user.district : meta.districts[0]?.name || '',
    area: '', disasterType: meta.disasterTypes[0], severity: meta.severities[Math.floor(meta.severities.length / 2)]?.name,
    peopleAffected: '', notes: '' });
  const [form, setForm] = useState(blank);
  const [now, setNow] = useState(Date.now());
  const [preview, setPreview] = useState(null);
  const [saved, setSaved] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const set = (k, v) => { setForm((f) => ({ ...f, [k]: v })); setSaved(null); };

  useEffect(() => { const t = setInterval(() => setNow(Date.now()), 30000); return () => clearInterval(t); }, []);
  // live priority + resource preview from the AI service while the form is filled in
  useEffect(() => {
    const people = Number(form.peopleAffected);
    if (!people || people < 1) { setPreview(null); return undefined; }
    let live = true;
    const t = setTimeout(() => api.predict({ district: form.district, disasterType: form.disasterType, severity: form.severity, peopleAffected: people })
      .then((p) => live && setPreview(p)).catch(() => live && setPreview(null)), 300);
    return () => { live = false; clearTimeout(t); };
  }, [form.district, form.disasterType, form.severity, form.peopleAffected]);

  const people = Number(form.peopleAffected) || 0;
  const step = (d) => set('peopleAffected', String(Math.max(1, people + d)));
  const risk = meta.districts.find((d) => d.name === form.district)?.riskScore;

  const submit = async (e) => {
    e.preventDefault();
    setError(null); setBusy(true);
    try { setSaved(await api.createIncident({ ...form, peopleAffected: people })); }
    catch (err) { setError(err.message); } finally { setBusy(false); }
  };

  const shown = saved || preview;
  const pr = shown?.priority;
  const rec = saved?.recommendedResources || preview?.recommendedResources;
  const source = saved?.predictionSource || preview?.source;
  return (
    <>
      <PageHead crumb="Field report · new" title="Report a Disaster Incident">
        <div className="cap">{isAdmin ? 'Administrator' : 'Field Worker'} · {user.username}</div>
      </PageHead>
      <div className="page">
        <div className="wrap">
          <form className="panel" onSubmit={submit}><div className="pb" style={{ padding: '18px 20px' }}>
            {error && <div className="err">{error}</div>}
            <div className="row2">
              <div><label className="lbl" htmlFor="district">District {risk && <span className="muted">· risk {risk}/5</span>}</label>
                <select id="district" className="inp" value={form.district} onChange={(e) => set('district', e.target.value)}>
                  {meta.districts.map((d) => <option key={d.code}>{d.name}</option>)}
                </select></div>
              <div><label className="lbl" htmlFor="area">Area / locality</label>
                <input id="area" className="inp" value={form.area} placeholder="Village, ward or locality" required maxLength={80}
                  onChange={(e) => set('area', e.target.value)} /></div>
            </div>

            <span className="lbl">Disaster type</span>
            <div className="seg types" style={{ gridTemplateColumns: `repeat(${meta.disasterTypes.length}, 1fr)` }}>
              {meta.disasterTypes.map((t) => <button type="button" key={t} className={form.disasterType === t ? 'on' : ''}
                onClick={() => set('disasterType', t)}>{TYPE_LABEL[t] || t}</button>)}
            </div>

            <span className="lbl">Severity</span>
            <div className="sev" style={{ gridTemplateColumns: `repeat(${meta.severities.length}, 1fr)` }}>
              {meta.severities.map((s) => <button type="button" key={s.name} className={form.severity === s.name ? 'on' : ''}
                style={{ '--sc': SEVERITY_COLOR[s.name] || 'var(--ink)' }} onClick={() => set('severity', s.name)}><i />{s.name}</button>)}
            </div>

            <div className="row2">
              <div><label className="lbl" htmlFor="people">People affected (estimate)</label>
                <div className="stepper">
                  <button type="button" onClick={() => step(people >= 1000 ? -100 : -10)} aria-label="Decrease">−</button>
                  <input id="people" inputMode="numeric" required placeholder="0" value={form.peopleAffected}
                    onChange={(e) => set('peopleAffected', e.target.value.replace(/\D/g, '').slice(0, 7))} />
                  <button type="button" onClick={() => step(people >= 1000 ? 100 : 10)} aria-label="Increase">+</button>
                </div></div>
              <div><span className="lbl">Reported at</span><div className="inp m" style={{ color: 'var(--mute)' }}>{fmtDateTime(saved?.createdAt || now)}</div></div>
            </div>

            <label className="lbl" htmlFor="notes">Notes (optional)</label>
            <textarea id="notes" className="inp" rows={4} maxLength={500} value={form.notes}
              placeholder="What is happening, what is needed most" onChange={(e) => set('notes', e.target.value)} />
            <div style={{ display: 'flex', gap: 10, marginTop: 22 }}>
              <button className="btn red" disabled={busy || !!saved || people < 1}>{busy ? 'Submitting…' : 'Submit report →'}</button>
              <button type="button" className="btn ghost" onClick={() => { setForm(blank()); setSaved(null); setError(null); }}>
                {saved ? 'New report' : 'Clear'}</button>
            </div>
          </div></form>

          <div className="panel">
            <div className="ph"><span className="cap ink">What happens next</span></div>
            <div className="pb flow">
              <div className="st"><div className={`n${saved ? ' done' : ''}`}>{saved ? '✓' : 1}</div>
                <div><b>Report saved</b><p>{saved ? `Incident ${incidentCode(saved.id)} stored with location and details.` : 'The incident is stored with its location and details.'}</p></div></div>
              <div className="st"><div className={`n${saved ? ' done' : ''}`}>{saved ? '✓' : 2}</div>
                <div><b>AI priority assigned</b><p>The model scores severity, people affected, disaster type and the district's location risk.</p></div></div>
              <div className="st"><div className={`n${saved ? ' done' : ' wait'}`}>{saved ? '✓' : 3}</div>
                <div><b>Sent to the dashboard</b><p>Administrators see it in the incident queue and allocate resources.</p></div></div>
              {pr && (
                <div className="result" style={{ '--rc': PRIORITY_COLOR[pr] }}>
                  <div className="cap">{saved ? 'Predicted priority' : 'Estimated priority · preview'}</div>
                  <div className="big">{pr} · {PRIORITY_NAME[pr].toUpperCase()}</div>
                  <div style={{ color: 'var(--mute)', fontSize: 13, marginTop: 4 }}>
                    Confidence {Math.round(shown.probabilities[pr] * 100)}% · {source}
                  </div>
                  {isFallback(source) && <div style={{ color: 'var(--p2)', fontSize: 12.5, marginTop: 4 }}>The AI service is offline, so a rule-based estimate was used.</div>}
                  {rec && (
                    <div style={{ marginTop: 10, fontSize: 13 }}>
                      <div className="cap" style={{ marginBottom: 4 }}>Suggested resources</div>
                      {Object.entries(rec).map(([k, v]) => <div key={k} style={{ display: 'flex', justifyContent: 'space-between' }}><span>{k}</span><b className="d">{fmtNum(v)}</b></div>)}
                    </div>
                  )}
                  {saved && <Link to={`/incidents/${saved.id}`} className="btn ghost" style={{ marginTop: 12, padding: '8px 14px' }}>Open incident →</Link>}
                </div>
              )}
            </div>
          </div>
        </div>
      </div>
    </>
  );
}
