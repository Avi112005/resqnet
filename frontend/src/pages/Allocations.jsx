import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/index.js';
import { ErrorBox, Loading, PageHead, useLoad } from '../components/ui.jsx';
import { pnum, PRIORITY_COLOR } from '../lib/domain.js';
import { fmtDateTime, fmtDay, fmtNum, fmtTime, incidentCode } from '../lib/format.js';

function exportCsv(rows) {
  const head = ['Time', 'Incident', 'Location', 'Priority', 'Resource', 'Quantity', 'Approved by'];
  // CSV/formula injection: a cell starting with = + - @ (or tab/CR) would run as a formula in Excel, so it is
  // prefixed with an apostrophe to make it plain text. Quotes are doubled and every cell is quoted.
  const esc = (v) => {
    let t = String(v ?? '');
    if (/^[=+\-@\t\r]/.test(t)) t = `'${t}`;
    return `"${t.replace(/"/g, '""')}"`;
  };
  const lines = [head, ...rows.map((a) => [fmtDateTime(a.allocatedAt), incidentCode(a.incidentId), a.incident.location,
    a.incident.priority, a.resourceType, a.quantity, a.allocatedBy])].map((r) => r.map(esc).join(','));
  const url = URL.createObjectURL(new Blob([lines.join('\r\n')], { type: 'text/csv' }));
  const link = Object.assign(document.createElement('a'), { href: url, download: 'resqnet-allocations.csv' });
  link.click();
  URL.revokeObjectURL(url);
}

export default function Allocations() {
  const [data, error] = useLoad(() => Promise.all([api.listAllocations(), api.listResources()]));
  const [list, resources] = data || [];
  const [filter, setFilter] = useState('');
  const [open, setOpen] = useState(false);

  const head = (actions) => <PageHead crumb="Audit trail · all incidents" title="Allocation History">{actions}</PageHead>;
  if (error) return <>{head()}<div className="page"><ErrorBox error={error} /></div></>;
  if (!list) return <>{head()}<Loading /></>;

  const incidents = [...new Map(list.map((a) => [a.incidentId, a.incident])).values()];
  const rows = filter ? list.filter((a) => a.incidentId === Number(filter)) : list;
  const days = [];
  for (const a of rows) {
    const d = fmtDay(a.allocatedAt);
    if (days.at(-1)?.[0] !== d) days.push([d, []]);
    days.at(-1)[1].push(a);
  }
  const totals = resources.map(({ resourceType: t }) => [t, rows.filter((a) => a.resourceType === t).reduce((s, a) => s + a.quantity, 0)]);

  return (
    <>
      {head(
        <div className="actions" style={{ position: 'relative' }}>
          <button className="btn ghost" onClick={() => setOpen(!open)}>{filter ? incidentCode(filter) : 'Filter'} ▾</button>
          {open && (
            <div className="panel" style={{ position: 'absolute', top: 46, left: 0, zIndex: 5, minWidth: 280 }}>
              {[['', 'All incidents'], ...incidents.map((i) => [String(i.id), `${incidentCode(i.id)} · ${i.location}`])].map(([v, l]) => (
                <div key={v} className="clickable" style={{ padding: '9px 14px', fontWeight: filter === v ? 600 : 400 }}
                  onClick={() => { setFilter(v); setOpen(false); }}>{l}</div>))}
            </div>
          )}
          <button className="btn ghost" onClick={() => exportCsv(rows)} disabled={!rows.length}>Export CSV</button>
        </div>,
      )}
      <div className="page">
        <div className="lay">
          <div className="panel"><div className="tl">
            {days.length === 0 && <div className="empty">No allocations yet.</div>}
            {days.map(([d, evs]) => (
              <div key={d}>
                <div className="day">{d}</div>
                {evs.map((a) => (
                  <div key={a.id} className="ev">
                    <span className="t m">{fmtTime(a.allocatedAt)}</span>
                    <span className="dot"><i style={{ background: PRIORITY_COLOR[a.incident.priority] }} /></span>
                    <div className="what"><b>{a.resourceType}</b> → <Link to={`/incidents/${a.incidentId}`}>{a.incident.location}</Link>{' '}
                      <span className={`pr c${pnum(a.incident.priority)}`}>{a.incident.priority}</span><br />
                      <span>{a.incident.disasterType} · approved by {a.allocatedBy}</span></div>
                    <span className="q">{fmtNum(a.quantity)}</span>
                  </div>
                ))}
              </div>
            ))}
          </div></div>
          <div className="panel"><div className="ph"><span className="cap ink">Total allocated</span></div>
            <div className="pb tot">
              {totals.map(([t, v]) => <div key={t}><span>{t}</span><b>{fmtNum(v)}</b></div>)}
              <p style={{ color: 'var(--mute)', fontSize: 12.5, marginTop: 10 }}>Every allocation is recorded with time, incident, quantity and the administrator who approved it.</p>
            </div></div>
        </div>
      </div>
    </>
  );
}
