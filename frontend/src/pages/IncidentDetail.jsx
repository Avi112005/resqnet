import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api/index.js';
import { useAuth } from '../auth.jsx';
import { ErrorBox, Gauge, Loading, PageHead, useLoad } from '../components/ui.jsx';
import { isFallback, pnum, PRIORITY_COLOR, SEVERITY_COLOR, TYPE_LABEL } from '../lib/domain.js';
import { fmtDateTime, fmtNum, incidentCode } from '../lib/format.js';

const ACTION = { P1: 'CRITICAL · ACT NOW', P2: 'MODERATE · RESPOND SOON', P3: 'LOW · MONITOR' };

export default function IncidentDetail() {
  const { id } = useParams();
  const { isAdmin, user } = useAuth();
  const [data, loadErr, reload] = useLoad(() => Promise.all([api.getIncident(id), api.listResources(), api.listAllocations(id), api.incidentUpdates(id)]), [id]);
  const [editing, setEditing] = useState(false);
  const [qty, setQty] = useState({});
  const [msg, setMsg] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const [inc, resources, allocs, history] = data || [];
  const need = inc?.recommendedResources || {}; // recommended by the AI service when the incident was reported
  const given = (rid) => (allocs || []).filter((a) => a.resourceId === rid).reduce((s, a) => s + a.quantity, 0);
  const left = (r) => Math.max(0, (need[r.resourceType] ?? 0) - given(r.id));

  // default "Allocate" = what is still needed, capped by stock
  useEffect(() => {
    if (!resources) return;
    setQty(Object.fromEntries(resources.map((r) => [r.id, String(Math.min(left(r), r.availableQuantity))])));
  }, [data]); // eslint-disable-line react-hooks/exhaustive-deps

  const title = <PageHead crumb="Incident" title="Incident details" />;
  if (loadErr) return <>{title}<div className="page"><ErrorBox error={loadErr} /><Link className="btn ghost" to="/incidents">← All incidents</Link></div></>;
  if (!data) return <>{title}<Loading /></>;

  const active = inc.status === 'ACTIVE';
  const canAllocate = isAdmin && active;
  const canUpdate = active && (isAdmin || inc.reportedBy === user.username);
  const items = resources.map((r) => ({ resourceId: r.id, quantity: Number(qty[r.id] || 0) }));
  const invalid = items.some((it) => it.quantity > resources.find((r) => r.id === it.resourceId).availableQuantity);
  const total = items.reduce((s, it) => s + it.quantity, 0);

  const allocate = async () => {
    setError(null); setMsg(null); setBusy(true);
    try {
      const made = await api.allocate({ incidentId: inc.id, items });
      setMsg(`Allocated ${made.map((a) => `${fmtNum(a.quantity)} ${resources.find((r) => r.id === a.resourceId).resourceType.toLowerCase()}`).join(', ')}.`);
      reload();
    } catch (err) { setError(err.message); } finally { setBusy(false); }
  };
  const resolve = async () => {
    if (!window.confirm(`Mark ${incidentCode(inc.id)} as resolved? It will leave the active queue.`)) return;
    setError(null); setBusy(true);
    try { await api.resolveIncident(inc.id); setMsg('Incident marked as resolved.'); reload(); }
    catch (err) { setError(err.message); } finally { setBusy(false); }
  };

  const p = inc.probabilities || {};
  return (
    <>
      <PageHead crumbMono crumb={`${incidentCode(inc.id)} · reported ${fmtDateTime(inc.createdAt)} by ${inc.reportedBy}`}
        title={`${inc.disasterType} — ${inc.district}, ${inc.area}`}>
        <div className="actions">
          {canUpdate && !editing && <button className="btn ghost" onClick={() => { setEditing(true); setMsg(null); setError(null); }} disabled={busy}>Update report</button>}
          {canAllocate && <button className="btn ghost" onClick={resolve} disabled={busy}>Mark resolved</button>}
          {canAllocate && <button className="btn red" onClick={allocate} disabled={busy || invalid || total === 0}>Confirm allocation</button>}
          {!active && <span className="tag done" style={{ padding: '8px 14px' }}>Resolved {inc.resolvedAt ? fmtDateTime(inc.resolvedAt) : ''}{inc.resolvedBy ? ` by ${inc.resolvedBy}` : ''}</span>}
        </div>
      </PageHead>
      <div className="page">
        <ErrorBox error={error} />
        {msg && <div className="ok">{msg}</div>}
        {editing && <UpdateForm inc={inc} onCancel={() => setEditing(false)}
          onSaved={(u) => { setEditing(false); setMsg(u.priority === inc.priority ? `Report updated. The AI assessed it again: still ${u.priority}.` : `Report updated. The AI assessed it again: priority changed from ${inc.priority} to ${u.priority}.`); reload(); }} />}
        <div className="top">
          <div className="pbox" style={{ background: PRIORITY_COLOR[inc.priority] }}>
            <div className="lab">AI PRIORITY</div>
            <div className="big">{inc.priority}</div>
            <div className="lab">{ACTION[inc.priority]}</div>
            <div className="probs">
              {['P1', 'P2', 'P3'].map((k) => (
                <div key={k}><span>{k}</span><span className="b"><i style={{ width: `${Math.round((p[k] || 0) * 100)}%` }} /></span><span>{(p[k] || 0).toFixed(2)}</span></div>
              ))}
            </div>
            <div style={{ fontSize: 12, opacity: 0.85, marginTop: 8 }}>{inc.predictionSource}</div>
            {inc.verifiedBy && inc.priority !== inc.aiPriority && (
              <div style={{ fontSize: 12.5, marginTop: 6, background: 'rgba(0,0,0,.18)', padding: '6px 8px' }}>
                AI said <b>{inc.aiPriority}</b> · corrected to {inc.priority} by {inc.verifiedBy}<br />“{inc.verificationReason}”</div>)}
            {inc.verifiedBy && inc.priority === inc.aiPriority && (
              <div style={{ fontSize: 12.5, marginTop: 6 }}>✓ Confirmed by {inc.verifiedBy}</div>)}
            {isFallback(inc.predictionSource) && <div style={{ fontSize: 12, marginTop: 4 }}>AI service was offline when this was reported; a rule-based estimate was used.</div>}
          </div>
          <div className="panel">
            <div className="facts">
              <div><div className="cap">Disaster type</div><b>{inc.disasterType}</b></div>
              <div><div className="cap">Severity</div><b style={{ color: SEVERITY_COLOR[inc.severity] }}>{inc.severity}</b></div>
              <div><div className="cap">People affected</div><b>{fmtNum(inc.peopleAffected)}</b></div>
              <div><div className="cap">Location risk</div><b>{inc.locationRisk} / 5</b></div>
              <div><div className="cap">Status</div><b>{active ? 'Active' : 'Resolved'}</b></div>
              <div><div className="cap">Severity multiplier</div><b>× {inc.severityMultiplier.toFixed(1)}</b></div>
            </div>
            <div style={{ padding: '10px 16px', fontSize: 13, color: 'var(--mute)' }}>{inc.notes || 'No notes.'}</div>
          </div>
        </div>

        {isAdmin && <VerifyPriority inc={inc} onSaved={(m) => { setMsg(m); reload(); }} />}

        <div className="panel" style={{ marginTop: 16 }}>
          <div className="ph"><span className="cap ink">Recommended resources · people affected × rate × severity</span>
            <span className="cap">{canAllocate ? 'Stock after allocation' : 'Stock'}</span></div>
          <table>
            <thead><tr><th>Resource</th><th style={{ textAlign: 'right' }}>Suggested</th><th style={{ textAlign: 'right' }}>Sent</th>
              <th style={{ textAlign: 'right' }}>Available</th>{canAllocate && <th>Allocate</th>}<th style={{ width: '30%' }}>Remaining</th></tr></thead>
            <tbody>
              {resources.map((r) => {
                const q = canAllocate ? Number(qty[r.id] || 0) : 0;
                const after = r.availableQuantity - q;
                const over = after < 0;
                return (
                  <tr key={r.id}>
                    <td>{r.resourceType}</td>
                    <td className="num" title={need[r.resourceType] == null ? 'This resource type was added after the incident was reported' : undefined}>{need[r.resourceType] == null ? '–' : fmtNum(need[r.resourceType])}</td>
                    <td className="num">{fmtNum(given(r.id))}</td>
                    <td className="num">{fmtNum(r.availableQuantity)}</td>
                    {canAllocate && <td><input className={`qty${over ? ' bad' : ''}`} inputMode="numeric" value={qty[r.id] ?? ''}
                      aria-label={`Allocate ${r.resourceType}`}
                      onChange={(e) => setQty({ ...qty, [r.id]: e.target.value.replace(/\D/g, '').slice(0, 6) })} /></td>}
                    <td><div className="after"><Gauge share={r.totalQuantity ? after / r.totalQuantity : 0} warn={r.totalQuantity ? after / r.totalQuantity < 0.4 : true} over={over} />
                      <span className="num" style={{ fontSize: 13, color: over ? 'var(--p1)' : undefined }}>{fmtNum(after)}</span></div></td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>

        <div className="panel" style={{ marginTop: 16 }}>
          <div className="ph"><span className="cap ink">Allocations for this incident</span><span className="cap">{allocs.length} records</span></div>
          {allocs.length === 0 ? <div className="empty">Nothing allocated yet.</div> : (
            <table>
              <thead><tr><th>Time</th><th>Resource</th><th style={{ textAlign: 'right' }}>Quantity</th><th>Approved by</th></tr></thead>
              <tbody>{allocs.map((a) => (
                <tr key={a.id}><td className="m" style={{ fontSize: 13 }}>{fmtDateTime(a.allocatedAt)}</td><td>{a.resourceType}</td>
                  <td className="num">{fmtNum(a.quantity)}</td><td>{a.allocatedBy}</td></tr>))}</tbody>
            </table>
          )}
        </div>

        <div className="panel" style={{ marginTop: 16 }}>
          <div className="ph"><span className="cap ink">Report history</span><span className="cap">{history.length} update{history.length === 1 ? '' : 's'}</span></div>
          <table>
            <thead><tr><th>Time</th><th>By</th><th>What changed</th><th>Priority</th></tr></thead>
            <tbody>
              {history.map((h) => (
                <tr key={h.id}><td className="m" style={{ fontSize: 13 }}>{fmtDateTime(h.updatedAt)}</td><td>{h.updatedBy}</td><td>{h.changes}</td>
                  <td><span className={`pr c${pnum(h.priorityBefore)}`}>{h.priorityBefore}</span> → <span className={`pr c${pnum(h.priorityAfter)}`}>{h.priorityAfter}</span></td></tr>
              ))}
              <tr><td className="m" style={{ fontSize: 13 }}>{fmtDateTime(inc.createdAt)}</td><td>{inc.reportedBy}</td><td>Reported</td><td /></tr>
            </tbody>
          </table>
        </div>
      </div>
    </>
  );
}

// Edit an active report when the situation changes. Saving makes the AI assess it again.
function UpdateForm({ inc, onCancel, onSaved }) {
  const { meta } = useAuth();
  const [form, setForm] = useState({ district: inc.district, area: inc.area, disasterType: inc.disasterType,
    severity: inc.severity, peopleAffected: String(inc.peopleAffected), notes: inc.notes || '' });
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const set = (k, v) => setForm((f) => ({ ...f, [k]: v }));
  const save = async (e) => {
    e.preventDefault(); setError(null); setBusy(true);
    try { onSaved(await api.updateIncident(inc.id, { ...form, peopleAffected: Number(form.peopleAffected) })); }
    catch (err) { setError(err.message); } finally { setBusy(false); }
  };
  return (
    <form className="panel" style={{ marginBottom: 16, borderLeft: '4px solid var(--ink)' }} onSubmit={save}>
      <div className="ph"><span className="cap ink">Update report</span><span className="cap">The AI will assess it again</span></div>
      <div className="pb">
        {error && <div className="err">{error}</div>}
        <div className="row2" style={{ marginBottom: 14 }}>
          <div><label className="lbl" htmlFor="u-d">District</label>
            <select id="u-d" className="inp" value={form.district} onChange={(e) => set('district', e.target.value)}>
              {meta.districts.map((d) => <option key={d.code}>{d.name}</option>)}</select></div>
          <div><label className="lbl" htmlFor="u-a">Area / locality</label>
            <input id="u-a" className="inp" required maxLength={80} value={form.area} onChange={(e) => set('area', e.target.value)} /></div>
        </div>
        <div className="row2" style={{ marginBottom: 14 }}>
          <div><span className="lbl">Disaster type</span>
            <div className="seg" style={{ gridTemplateColumns: `repeat(${meta.disasterTypes.length}, 1fr)` }}>
              {meta.disasterTypes.map((t) => <button type="button" key={t} className={form.disasterType === t ? 'on' : ''}
                onClick={() => set('disasterType', t)}>{TYPE_LABEL[t] || t}</button>)}</div></div>
          <div><span className="lbl">Severity</span>
            <div className="seg" style={{ gridTemplateColumns: `repeat(${meta.severities.length}, 1fr)` }}>
              {meta.severities.map((s) => <button type="button" key={s.name} className={form.severity === s.name ? 'on' : ''}
                onClick={() => set('severity', s.name)}>{s.name}</button>)}</div></div>
        </div>
        <div className="row2" style={{ marginBottom: 14 }}>
          <div><label className="lbl" htmlFor="u-p">People affected</label>
            <input id="u-p" className="inp" inputMode="numeric" required value={form.peopleAffected}
              onChange={(e) => set('peopleAffected', e.target.value.replace(/\D/g, '').slice(0, 7))} /></div>
          <div><label className="lbl" htmlFor="u-n">Notes</label>
            <input id="u-n" className="inp" maxLength={500} value={form.notes} onChange={(e) => set('notes', e.target.value)} /></div>
        </div>
        <div style={{ display: 'flex', gap: 10 }}>
          <button className="btn red" disabled={busy || !Number(form.peopleAffected)}>{busy ? 'Saving…' : 'Save changes'}</button>
          <button type="button" className="btn ghost" onClick={onCancel}>Cancel</button>
        </div>
      </div>
    </form>
  );
}

// An administrator confirms the AI's priority or corrects it with a reason. Verified incidents become
// training data for the next model version (Admin page → Retrain).
function VerifyPriority({ inc, onSaved }) {
  const [choice, setChoice] = useState(inc.priority);
  const [reason, setReason] = useState('');
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => { setChoice(inc.priority); setReason(''); }, [inc]);
  const correcting = choice !== inc.aiPriority;
  const save = async () => {
    setError(null); setBusy(true);
    try {
      const u = await api.verifyPriority(inc.id, choice, reason);
      onSaved(u.priority === u.aiPriority ? `AI priority ${u.priority} confirmed. This incident is now training data.`
        : `Priority set to ${u.priority} (AI said ${u.aiPriority}). This correction is now training data.`);
    } catch (err) { setError(err.message); } finally { setBusy(false); }
  };
  return (
    <div className="panel" style={{ marginTop: 16 }}>
      <div className="ph"><span className="cap ink">Check the AI's priority</span>
        <span className="cap">{inc.verifiedBy ? `Verified by ${inc.verifiedBy} · ${fmtDateTime(inc.verifiedAt)}` : 'Not verified yet'}</span></div>
      <div className="pb">
        {error && <div className="err">{error}</div>}
        <div className="rowf" style={{ gridTemplateColumns: 'auto 1fr auto', alignItems: 'end' }}>
          <div><span className="lbl">Correct priority</span>
            <div className="seg" style={{ gridTemplateColumns: 'repeat(3, 56px)' }}>
              {['P1', 'P2', 'P3'].map((p) => <button type="button" key={p} className={choice === p ? 'on' : ''} onClick={() => setChoice(p)}>{p}</button>)}
            </div></div>
          <div><label className="lbl" htmlFor="vr">{correcting ? 'Reason for the change (required)' : 'Note (optional)'}</label>
            <input id="vr" className="inp" maxLength={300} value={reason} onChange={(e) => setReason(e.target.value)}
              placeholder={correcting ? `Why is it ${choice} and not ${inc.aiPriority}?` : 'e.g. matches the field situation'} /></div>
          <button className="btn" disabled={busy || (correcting && !reason.trim())} onClick={save}>
            {correcting ? `Set ${choice}` : `Confirm ${choice}`}</button>
        </div>
        <p className="muted" style={{ fontSize: 12.5, marginTop: 8 }}>
          The AI predicted <b>{inc.aiPriority}</b>. Confirmed and corrected priorities are used to retrain the model.
        </p>
      </div>
    </div>
  );
}
