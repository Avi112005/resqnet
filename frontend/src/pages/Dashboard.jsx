import { useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../api/index.js';
import { useAuth } from '../auth.jsx';
import { IncidentsByType, StockTrend } from '../components/Charts.jsx';
import { ErrorBox, Gauge, Loading, PageHead, shareOf, useLoad } from '../components/ui.jsx';
import { pnum, PRIORITY_COLOR } from '../lib/domain.js';
import { fmtAge, fmtNum } from '../lib/format.js';

const DAY = 24 * 3600 * 1000;

export default function Dashboard() {
  const nav = useNavigate();
  const { meta } = useAuth();
  const [data, error, reload] = useLoad(() => Promise.all([
    api.listIncidents({ status: 'ACTIVE' }), api.listResources(), api.listAllocations(), api.stockHistory()]));
  useEffect(() => { const t = setInterval(reload, 30000); return () => clearInterval(t); }, []); // eslint-disable-line

  const head = <PageHead crumb="Operations overview" title="Situation Dashboard"><div className="cap">Auto-refresh · 30 s</div></PageHead>;
  if (!data) return <>{head}{error ? <div className="page"><ErrorBox error={error} /></div> : <Loading />}</>;

  const [incidents, resources, allocations, history] = data;
  const count = (p) => incidents.filter((i) => i.priority === p).length;
  const people = incidents.reduce((s, i) => s + i.peopleAffected, 0);
  const places = new Set(incidents.map((i) => i.location)).size;
  const lowest = [...resources].sort((a, b) => shareOf(a) - shareOf(b))[0];
  const recent = allocations.filter((a) => Date.now() - new Date(a.allocatedAt) < DAY);

  // district grid: colour = most urgent active incident in that district
  const worst = {};
  for (const i of incidents) if (!worst[i.district] || i.priority < worst[i.district]) worst[i.district] = i.priority;
  const rows = Math.max(...meta.districts.map((d) => d.gridRow));
  const cols = Math.max(...meta.districts.map((d) => d.gridCol));
  const cls = { P1: 'r', P2: 'a', P3: 'g' };

  return (
    <>
      {head}
      <div className="page">
        <ErrorBox error={error} />
        <div className="kpis">
          <div className="kpi alert"><div className="cap">Critical (P1)</div><b className="c1">{count('P1')}</b><small>needs immediate action</small></div>
          <div className="kpi"><div className="cap">Active incidents</div><b>{incidents.length}</b><small>{count('P2')} P2 · {count('P3')} P3</small></div>
          <div className="kpi"><div className="cap">People affected</div><b>{fmtNum(people)}</b><small>across {places} location{places === 1 ? '' : 's'}</small></div>
          {lowest
            ? <div className="kpi"><div className="cap">Lowest stock</div><b>{fmtNum(lowest.availableQuantity)}</b>
                <small>{lowest.resourceType.toLowerCase()} · of {fmtNum(lowest.totalQuantity)}</small></div>
            : <div className="kpi"><div className="cap">Stock</div><b>–</b><small>no resource types yet</small></div>}
          <div className="kpi"><div className="cap">Allocations · last 24 h</div><b>{recent.length}</b>
            <small>to {new Set(recent.map((a) => a.incidentId)).size} incident(s)</small></div>
        </div>

        <div className="dash">
          <div className="panel">
            <div className="ph"><span className="cap ink">Incident queue · sorted by AI priority</span><span className="cap">People · Age</span></div>
            {incidents.length === 0 && <div className="empty">No active incidents.</div>}
            {incidents.map((i) => (
              <div key={i.id} className="q clickable" onClick={() => nav(`/incidents/${i.id}`)}>
                <div className="s" style={{ background: PRIORITY_COLOR[i.priority] }} />
                <div className={`pr c${pnum(i.priority)}`}>{i.priority}</div>
                <div><div className="loc">{i.location}</div><div className="sub">{i.disasterType} · {i.severity} severity</div></div>
                <div className="num">{fmtNum(i.peopleAffected)}</div>
                <div className="age m">{fmtAge(i.createdAt)}</div>
              </div>
            ))}
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
            <div className="panel">
              <div className="ph"><span className="cap ink">District status</span><span className="cap">{meta.districts.length} districts</span></div>
              <div className="pb">
                <div className="map" style={{ gridTemplateColumns: `repeat(${cols}, 1fr)`, gridTemplateRows: `repeat(${rows}, 30px)` }}>
                  {meta.districts.map((d) => (
                    <div key={d.code} className={cls[worst[d.name]] || ''} style={{ gridRow: d.gridRow, gridColumn: d.gridCol }}
                      title={`${d.name} · risk ${d.riskScore}/5${worst[d.name] ? ` · ${worst[d.name]} incident` : ''}`}>{d.code}</div>
                  ))}
                </div>
                <div className="legend">
                  <span><i style={{ background: 'var(--p1)' }} />P1</span><span><i style={{ background: 'var(--p2)' }} />P2</span>
                  <span><i style={{ background: 'var(--p3)' }} />P3</span><span><i style={{ background: '#e7e0d1' }} />No incident</span>
                </div>
              </div>
            </div>
            <div className="panel">
              <div className="ph"><span className="cap ink">Stock available</span><span className="cap">% left</span></div>
              <div className="pb">
                {resources.length === 0 && <div className="muted">No resource types yet.</div>}
                {resources.map((r) => {
                  const v = shareOf(r);
                  return (
                    <div key={r.id} className="stock">
                      <span>{r.resourceType}</span><Gauge share={v} warn={v < 0.4} />
                      <span className="num">{r.totalQuantity ? `${Math.round(v * 100)}%` : '–'}</span>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>
        </div>

        <div className="charts">
          <div className="panel">
            <div className="ph"><span className="cap ink">Active incidents by type</span><span className="cap">Stacked by AI priority</span></div>
            <div className="pb"><IncidentsByType incidents={incidents} types={meta.disasterTypes} /></div>
          </div>
          <div className="panel">
            <div className="ph"><span className="cap ink">Stock left · last 72 hours</span><span className="cap">% of capacity</span></div>
            <div className="pb"><StockTrend resources={resources} history={history} /></div>
          </div>
        </div>
      </div>
    </>
  );
}
