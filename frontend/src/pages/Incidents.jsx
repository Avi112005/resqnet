import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../api/index.js';
import { useAuth } from '../auth.jsx';
import { ErrorBox, Loading, PageHead, useLoad } from '../components/ui.jsx';
import { pnum } from '../lib/domain.js';
import { fmtAge, fmtDateTime, fmtNum, incidentCode } from '../lib/format.js';

export default function Incidents() {
  const nav = useNavigate();
  const { user, isAdmin, meta } = useAuth();
  const [status, setStatus] = useState('ACTIVE');
  // field workers start with their own district; everyone can switch to all districts
  const [district, setDistrict] = useState(isAdmin ? '' : user.district);
  const [q, setQ] = useState('');
  const [list, error] = useLoad(() => api.listIncidents({ status, district }), [status, district]);
  const rows = (list || []).filter((i) => !q || `${i.location} ${i.disasterType} ${incidentCode(i.id)}`.toLowerCase().includes(q.toLowerCase()));

  return (
    <>
      <PageHead crumb="All reports · sorted by AI priority" title="Incidents">
        <div className="actions" style={{ alignItems: 'center' }}>
          <select className="inp" aria-label="District" style={{ width: 190, padding: '8px 32px 8px 10px', fontSize: 14 }} value={district}
            onChange={(e) => setDistrict(e.target.value)}>
            <option value="">All districts</option>
            {meta.districts.map((d) => <option key={d.code} value={d.name}>{d.name}{d.name === user.district ? ' (mine)' : ''}</option>)}
          </select>
          <input className="inp" style={{ width: 200, padding: '8px 10px', fontSize: 14 }} placeholder="Search location or type"
            value={q} onChange={(e) => setQ(e.target.value)} />
          <div className="seg" style={{ gridTemplateColumns: 'repeat(3, auto)' }}>
            {[['ACTIVE', 'Active'], ['RESOLVED', 'Resolved'], ['ALL', 'All']].map(([s, l]) =>
              <button key={s} className={status === s ? 'on' : ''} style={{ padding: '8px 14px' }} onClick={() => setStatus(s)}>{l}</button>)}
          </div>
        </div>
      </PageHead>
      <div className="page">
        <ErrorBox error={error} />
        {!list && !error ? <Loading /> : (
          <div className="panel">
            <table>
              <thead><tr><th>Priority</th><th>Incident</th><th>Location</th><th>Type · Severity</th>
                <th style={{ textAlign: 'right' }}>People</th><th>Reported</th><th>Status</th></tr></thead>
              <tbody>
                {rows.map((i) => (
                  <tr key={i.id} className="clickable" onClick={() => nav(`/incidents/${i.id}`)}>
                    <td><span className={`tag t${pnum(i.priority)}`}>{i.priority}</span>
                      {i.verifiedBy && <span className="muted" style={{ fontSize: 12, marginLeft: 6 }}
                        title={i.priority === i.aiPriority ? `Confirmed by ${i.verifiedBy}` : `AI said ${i.aiPriority}; corrected by ${i.verifiedBy}`}>
                        {i.priority === i.aiPriority ? '✓' : `AI ${i.aiPriority}`}</span>}</td>
                    <td className="m" style={{ fontSize: 13 }}>{incidentCode(i.id)}</td>
                    <td style={{ fontWeight: 600 }}>{i.location}</td>
                    <td>{i.disasterType} · <span className="muted">{i.severity}</span></td>
                    <td className="num">{fmtNum(i.peopleAffected)}</td>
                    <td><span className="m" style={{ fontSize: 13 }}>{fmtDateTime(i.createdAt)}</span> <span className="muted">· {fmtAge(i.createdAt)} ago</span></td>
                    <td>{i.status === 'ACTIVE' ? <span className="cap ink">Active</span> : <span className="tag done">Resolved</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {rows.length === 0 && <div className="empty">No incidents match{district ? ` in ${district}` : ''}.{district && <> <button className="signout" style={{ color: 'var(--sig)' }} onClick={() => setDistrict('')}>Show all districts</button></>}</div>}
          </div>
        )}
      </div>
    </>
  );
}
