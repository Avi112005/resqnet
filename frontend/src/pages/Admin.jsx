import { useEffect, useState } from 'react';
import { api } from '../api/index.js';
import { useAuth } from '../auth.jsx';
import { ErrorBox, Loading, PageHead, useLoad } from '../components/ui.jsx';
import { fmtDateTime, fmtNum } from '../lib/format.js';

// Administration: user accounts, recommendation settings (report Table 4.2), resource types and AI model details.
export default function Admin() {
  const { meta } = useAuth();
  return (
    <>
      <PageHead crumb="Administration" title="Users & Settings" />
      <div className="page" style={{ display: 'grid', gap: 16 }}>
        <Users />
        <div className="lower" style={{ marginTop: 0 }}>
          <Severities />
          <Model model={meta.model} />
        </div>
        <ModelVersions />
        <Resources />
      </div>
    </>
  );
}

function Notice({ ok, error }) {
  return <>{error && <div className="err">{error}</div>}{ok && <div className="ok">{ok}</div>}</>;
}

// ---------------------------------------------------------------- users
function Users() {
  const { user: me, meta } = useAuth();
  const [users, loadErr, reload] = useLoad(() => api.listUsers());
  const empty = { username: '', password: '', role: 'FIELD_WORKER', district: meta.districts[0]?.name || '' };
  const [form, setForm] = useState(empty);
  const [msg, setMsg] = useState({});
  const [busy, setBusy] = useState(false);
  const run = async (fn, ok) => {
    setMsg({}); setBusy(true);
    try { await fn(); setMsg({ ok }); reload(); } catch (e) { setMsg({ error: e.message }); } finally { setBusy(false); }
  };
  const create = (e) => { e.preventDefault(); run(async () => { await api.createUser(form); setForm(empty); }, `Account ${form.username} created. They choose their own password at first sign-in.`); };
  const resetPassword = (u) => {
    const pw = window.prompt(`Temporary password for ${u.username} (at least 8 characters). They will choose their own at next sign-in:`);
    if (pw) run(() => api.updateUser(u.id, { password: pw }), `Temporary password set for ${u.username}. They must change it at next sign-in.`);
  };

  return (
    <div className="panel">
      <div className="ph"><span className="cap ink">User accounts</span><span className="cap">{users ? `${users.length} accounts` : ''}</span></div>
      <div className="pb">
        <ErrorBox error={loadErr} />
        <Notice {...msg} />
        <form className="rowf" style={{ gridTemplateColumns: '1fr 1fr auto 1fr auto', marginBottom: 16 }} onSubmit={create}>
          <div><label className="lbl" htmlFor="nu">Username</label>
            <input id="nu" className="inp" required pattern="[a-z0-9._\-]{3,50}" title="3-50 lowercase letters, digits, dot, dash or underscore"
              placeholder="field.surat" value={form.username} onChange={(e) => setForm({ ...form, username: e.target.value.toLowerCase() })} /></div>
          <div><label className="lbl" htmlFor="np">Password</label>
            <input id="np" className="inp" type="password" required minLength={8} maxLength={72} autoComplete="new-password"
              value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} /></div>
          <div><span className="lbl">Role</span>
            <div className="seg" style={{ gridTemplateColumns: '1fr 1fr' }}>
              {[['FIELD_WORKER', 'Field worker'], ['ADMIN', 'Admin']].map(([r, l]) =>
                <button type="button" key={r} className={form.role === r ? 'on' : ''} style={{ padding: '10px 12px' }} onClick={() => setForm({ ...form, role: r })}>{l}</button>)}
            </div></div>
          <div><label className="lbl" htmlFor="nd">District</label>
            <select id="nd" className="inp" value={form.district} onChange={(e) => setForm({ ...form, district: e.target.value })}>
              {meta.districts.map((d) => <option key={d.code}>{d.name}</option>)}
            </select></div>
          <button className="btn" disabled={busy}>Add user</button>
        </form>
      </div>
      {!users ? <Loading /> : (
        <table>
          <thead><tr><th>Username</th><th>Role</th><th>District</th><th>Created</th><th>Status</th><th /></tr></thead>
          <tbody>{users.map((u) => (
            <tr key={u.id} style={{ opacity: u.active ? 1 : 0.55 }}>
              <td style={{ fontWeight: 600 }}>{u.username}{u.username === me.username && <span className="muted"> · you</span>}</td>
              <td>{u.role === 'ADMIN' ? 'Administrator' : 'Field worker'}</td>
              <td>{u.district}</td>
              <td className="m" style={{ fontSize: 13 }}>{fmtDateTime(u.createdAt)}</td>
              <td>{!u.active ? <span className="tag done">Disabled</span> : u.mustChangePassword
                ? <span className="cap" style={{ color: 'var(--p2)' }} title="Must choose a new password at next sign-in">Temporary password</span>
                : <span className="cap ink">Active</span>}</td>
              <td style={{ textAlign: 'right', whiteSpace: 'nowrap' }}>
                <button className="signout" style={{ color: 'var(--ink)' }} disabled={busy} onClick={() => resetPassword(u)}>Reset password</button>{' · '}
                <button className="signout" style={{ color: u.active ? 'var(--p1)' : 'var(--p3)' }} disabled={busy || u.username === me.username}
                  onClick={() => run(() => api.updateUser(u.id, { active: !u.active }), `${u.username} ${u.active ? 'disabled' : 'enabled'}.`)}>
                  {u.active ? 'Disable' : 'Enable'}</button>
              </td>
            </tr>))}</tbody>
        </table>
      )}
    </div>
  );
}

// ---------------------------------------------------------------- severity multipliers
function Severities() {
  const { meta, reloadMeta } = useAuth();
  const [values, setValues] = useState({});
  const [msg, setMsg] = useState({});
  useEffect(() => setValues(Object.fromEntries(meta.severities.map((s) => [s.name, String(s.multiplier)]))), [meta]);
  const save = async (name) => {
    setMsg({});
    try { await api.updateSeverity(name, Number(values[name])); await reloadMeta(); setMsg({ ok: `${name} multiplier saved. It applies to incidents reported from now on.` }); }
    catch (e) { setMsg({ error: e.message }); }
  };
  return (
    <div className="panel">
      <div className="ph"><span className="cap ink">Severity multipliers</span><span className="cap">Recommendation formula</span></div>
      <div className="pb">
        <Notice {...msg} />
        <p className="muted" style={{ fontSize: 13, marginBottom: 12 }}>Suggested quantity = people affected × resource rate × severity multiplier (rounded up, at least the resource's minimum).</p>
        {meta.severities.map((s) => (
          <div key={s.name} className="rowf" style={{ gridTemplateColumns: '1fr 120px auto', marginBottom: 10, alignItems: 'center' }}>
            <b className="d">{s.name}</b>
            <input className="inp" inputMode="decimal" aria-label={`${s.name} multiplier`} value={values[s.name] ?? ''}
              onChange={(e) => setValues({ ...values, [s.name]: e.target.value.replace(/[^\d.]/g, '') })} />
            <button className="btn ghost" style={{ padding: '9px 14px' }} disabled={String(s.multiplier) === values[s.name] || !Number(values[s.name])}
              onClick={() => save(s.name)}>Save</button>
          </div>
        ))}
      </div>
    </div>
  );
}

// ---------------------------------------------------------------- AI model details
function Model({ model }) {
  if (!model) {
    return (
      <div className="panel"><div className="ph"><span className="cap ink">AI model</span></div>
        <div className="pb"><div className="err">The AI service is not reachable. New reports are prioritised with the fallback rule and labelled so.</div></div></div>
    );
  }
  const imp = Object.entries(model.feature_importance || {}).sort((a, b) => b[1] - a[1]);
  const pct = (v) => `${(v * 100).toFixed(1)}%`;
  return (
    <div className="panel">
      <div className="ph"><span className="cap ink">AI model in use</span><span className="cap">{model.model}</span></div>
      <div className="facts" style={{ gridTemplateColumns: 'repeat(3, 1fr)' }}>
        <div><div className="cap">Test accuracy</div><b>{pct(model.accuracy)}</b></div>
        <div><div className="cap">Cross-validation</div><b>{pct(model.cv_mean)} ± {pct(model.cv_std)}</b></div>
        <div><div className="cap">P1 recall</div><b>{model.p1_recall.toFixed(3)}</b></div>
      </div>
      <div className="pb">
        <div className="cap" style={{ marginBottom: 8 }}>Feature importance · trained on {fmtNum(model.trained_on_records)} records{model.real_records ? ` (${model.real_records} verified incidents)` : ''}</div>
        {imp.map(([k, v]) => (
          <div key={k} className="stock" style={{ gridTemplateColumns: '150px 1fr 54px' }}>
            <span>{k.replace(/_/g, ' ')}</span>
            <div style={{ height: 10, background: '#e3dccd' }}><div style={{ width: pct(v), height: '100%', background: 'var(--ink)' }} /></div>
            <span className="num">{v.toFixed(2)}</span>
          </div>
        ))}
      </div>
    </div>
  );
}

// ---------------------------------------------------------------- resource types and rates
function Resources() {
  const [resources, loadErr, reload] = useLoad(() => api.listResources());
  const [rates, setRates] = useState({});
  const [msg, setMsg] = useState({});
  const blank = { resourceType: '', initialQuantity: '0', ratePerPerson: '', minQuantity: '0' };
  const [form, setForm] = useState(blank);
  useEffect(() => {
    if (resources) setRates(Object.fromEntries(resources.map((r) => [r.id, { rate: String(r.ratePerPerson), min: String(r.minQuantity) }])));
  }, [resources]);

  const saveRate = async (r) => {
    setMsg({});
    try {
      await api.updateRate(r.id, { ratePerPerson: Number(rates[r.id].rate), minQuantity: Number(rates[r.id].min) });
      setMsg({ ok: `${r.resourceType} rate saved. It applies to incidents reported from now on.` }); reload();
    } catch (e) { setMsg({ error: e.message }); }
  };
  const add = async (e) => {
    e.preventDefault(); setMsg({});
    try {
      await api.addResourceType({ resourceType: form.resourceType, initialQuantity: Number(form.initialQuantity),
        ratePerPerson: Number(form.ratePerPerson), minQuantity: Number(form.minQuantity) });
      setMsg({ ok: `${form.resourceType} added.` }); setForm(blank); reload();
    } catch (err) { setMsg({ error: err.message }); }
  };
  const num = (v) => v.replace(/[^\d.]/g, '');

  return (
    <div className="panel">
      <div className="ph"><span className="cap ink">Resource types & recommendation rates</span><span className="cap">Per person affected</span></div>
      <div className="pb">
        <ErrorBox error={loadErr} />
        <Notice {...msg} />
        {!resources ? <Loading /> : (
          <table style={{ marginBottom: 18 }}>
            <thead><tr><th>Resource</th><th style={{ textAlign: 'right' }}>In stock</th><th>Rate per person</th><th>Minimum per incident</th><th /></tr></thead>
            <tbody>{resources.map((r) => {
              const v = rates[r.id] || { rate: '', min: '' };
              const changed = v.rate !== String(r.ratePerPerson) || v.min !== String(r.minQuantity);
              return (
                <tr key={r.id}>
                  <td style={{ fontWeight: 600 }}>{r.resourceType}</td>
                  <td className="num">{fmtNum(r.availableQuantity)} / {fmtNum(r.totalQuantity)}</td>
                  <td><input className="qty" inputMode="decimal" aria-label={`${r.resourceType} rate`} value={v.rate}
                    onChange={(e) => setRates({ ...rates, [r.id]: { ...v, rate: num(e.target.value) } })} />
                    {Number(v.rate) > 0 && <span className="muted" style={{ fontSize: 12.5, marginLeft: 8 }}>≈ 1 per {fmtNum(Math.round(1 / Number(v.rate) * 10) / 10)} people</span>}</td>
                  <td><input className="qty" inputMode="numeric" aria-label={`${r.resourceType} minimum`} value={v.min}
                    onChange={(e) => setRates({ ...rates, [r.id]: { ...v, min: e.target.value.replace(/\D/g, '') } })} /></td>
                  <td style={{ textAlign: 'right' }}><button className="btn ghost" style={{ padding: '7px 12px' }} disabled={!changed || v.rate === '' || v.min === ''}
                    onClick={() => saveRate(r)}>Save</button></td>
                </tr>
              );
            })}</tbody>
          </table>
        )}
        <div className="cap ink" style={{ marginBottom: 8 }}>Add a resource type</div>
        <form className="rowf" style={{ gridTemplateColumns: '1.4fr 1fr 1fr 1fr auto' }} onSubmit={add}>
          <div><label className="lbl" htmlFor="rn">Name</label>
            <input id="rn" className="inp" required maxLength={40} placeholder="e.g. Blankets" value={form.resourceType}
              onChange={(e) => setForm({ ...form, resourceType: e.target.value })} /></div>
          <div><label className="lbl" htmlFor="rq">Initial stock</label>
            <input id="rq" className="inp" inputMode="numeric" required value={form.initialQuantity}
              onChange={(e) => setForm({ ...form, initialQuantity: e.target.value.replace(/\D/g, '') })} /></div>
          <div><label className="lbl" htmlFor="rr">Rate per person</label>
            <input id="rr" className="inp" inputMode="decimal" required placeholder="e.g. 0.5" value={form.ratePerPerson}
              onChange={(e) => setForm({ ...form, ratePerPerson: num(e.target.value) })} /></div>
          <div><label className="lbl" htmlFor="rm">Minimum</label>
            <input id="rm" className="inp" inputMode="numeric" required value={form.minQuantity}
              onChange={(e) => setForm({ ...form, minQuantity: e.target.value.replace(/\D/g, '') })} /></div>
          <button className="btn">Add</button>
        </form>
      </div>
    </div>
  );
}

// ---------------------------------------------------------------- model versions and retraining
function ModelVersions() {
  const { reloadMeta } = useAuth();
  const [status, loadErr, reload] = useLoad(() => api.modelStatus());
  const [msg, setMsg] = useState({});
  const [busy, setBusy] = useState(false);
  const run = async (fn, ok) => {
    setMsg({}); setBusy(true);
    try { const r = await fn(); await reloadMeta(); reload(); setMsg({ ok: ok(r) }); }
    catch (e) { setMsg({ error: e.message }); } finally { setBusy(false); }
  };
  const retrain = () => run(() => api.retrainModel(),
    (r) => `Model v${r.active} trained with ${status.verifiedIncidents} verified incident(s) and is now in use.`);
  const activate = (v) => {
    if (window.confirm(`Use model version ${v} for new predictions?`)) run(() => api.activateModel(v), () => `Model v${v} is now in use.`);
  };
  const pct = (v) => `${(v * 100).toFixed(1)}%`;

  return (
    <div className="panel">
      <div className="ph"><span className="cap ink">Model versions & retraining</span><span className="cap">Learning from verified incidents</span></div>
      <div className="pb">
        <ErrorBox error={loadErr} />
        <Notice {...msg} />
        {!status ? <Loading /> : (
          <>
            <div className="rowf" style={{ gridTemplateColumns: '1fr auto', alignItems: 'center', marginBottom: 14 }}>
              <div style={{ fontSize: 14 }}>
                <b className="d" style={{ fontSize: 22 }}>{status.verifiedIncidents}</b> incidents with a verified priority
                {' '}· <b>{status.corrections}</b> correction{status.corrections === 1 ? '' : 's'} of the AI
                <div className="muted" style={{ fontSize: 12.5, marginTop: 2 }}>
                  Confirm or correct priorities on an incident's page. Retraining combines them with the original dataset
                  (verified incidents count 3 times). Every version is tested on the same held-out data, so the accuracy can be compared.
                </div>
              </div>
              <button className="btn red" disabled={busy || !status.ai || status.verifiedIncidents < status.minimumForRetraining} onClick={retrain}
                title={status.verifiedIncidents < status.minimumForRetraining ? `Needs at least ${status.minimumForRetraining} verified incidents` : undefined}>
                {busy ? 'Working…' : 'Retrain model'}</button>
            </div>
            {!status.ai && <div className="err">The AI service is not reachable, so the model versions cannot be shown or changed.</div>}
          </>
        )}
      </div>
      {status?.ai && (
        <table>
          <thead><tr><th>Version</th><th>Created</th><th>By</th><th>Training data</th>
            <th style={{ textAlign: 'right' }}>Test accuracy</th><th style={{ textAlign: 'right' }}>Cross-validation</th>
            <th style={{ textAlign: 'right' }}>P1 recall</th><th /></tr></thead>
          <tbody>{[...status.ai.versions].reverse().map((v) => (
            <tr key={v.version}>
              <td style={{ fontWeight: 600 }}>v{v.version}{v.version === status.ai.active && <span className="cap" style={{ color: 'var(--p3)', marginLeft: 8 }}>In use</span>}</td>
              <td className="m" style={{ fontSize: 13 }}>{fmtDateTime(v.created_at)}</td>
              <td>{v.created_by}</td>
              <td>{v.source} · {fmtNum(v.records)} records</td>
              <td className="num">{pct(v.accuracy)}</td>
              <td className="num">{pct(v.cv_mean)} ± {pct(v.cv_std)}</td>
              <td className="num">{v.p1_recall.toFixed(3)}</td>
              <td style={{ textAlign: 'right' }}>{v.version !== status.ai.active &&
                <button className="btn ghost" style={{ padding: '6px 12px' }} disabled={busy} onClick={() => activate(v.version)}>Use this</button>}</td>
            </tr>))}</tbody>
        </table>
      )}
    </div>
  );
}
