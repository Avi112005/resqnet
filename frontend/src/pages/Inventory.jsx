import { useEffect, useState } from 'react';
import { api } from '../api/index.js';
import { useAuth } from '../auth.jsx';
import { ErrorBox, Gauge, Loading, PageHead, shareOf, useLoad } from '../components/ui.jsx';
import { fmtDateTime, fmtNum, fmtShort } from '../lib/format.js';

export default function Inventory() {
  const { user } = useAuth();
  const [data, loadErr, reload] = useLoad(() => Promise.all([api.listResources(), api.stockHistory(), api.listIncidents({ status: 'ACTIVE' })]));
  const [resourceId, setResourceId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [error, setError] = useState(null);
  const [msg, setMsg] = useState(null);
  const [busy, setBusy] = useState(false);
  const [resources, history, incidents] = data || [];
  useEffect(() => { if (resources?.length && !resourceId) setResourceId(String(resources[0].id)); }, [resources, resourceId]);

  const head = (upd) => <PageHead crumb={`Relief stock · ${user.district} EOC warehouse`} title="Resource Inventory"><div className="cap">{upd}</div></PageHead>;
  if (loadErr) return <>{head('')}<div className="page"><ErrorBox error={loadErr} /></div></>;
  if (!data) return <>{head('')}<Loading /></>;

  const save = async (e) => {
    e.preventDefault();
    setError(null); setMsg(null); setBusy(true);
    try {
      const r = await api.addStock({ resourceId: Number(resourceId), quantity: Number(quantity) });
      setMsg(`Added ${fmtNum(quantity)} ${r.resourceType.toLowerCase()}. Now ${fmtNum(r.availableQuantity)} available.`);
      setQuantity(''); reload();
    } catch (err) { setError(err.message); } finally { setBusy(false); }
  };

  const lowest = [...resources].sort((a, b) => shareOf(a) - shareOf(b))[0];
  const lowShare = lowest ? shareOf(lowest) : 1;
  const p1 = incidents.filter((i) => i.priority === 'P1').length;
  const words = ['No', 'One', 'Two', 'Three', 'Four', 'Five', 'Six'];

  return (
    <>
      {head(history[0] ? `Last change ${fmtDateTime(history[0].at)}` : 'No stock changes yet')}
      <div className="page">
        <div className="tiles">
          {resources.map((r) => {
            const share = shareOf(r);
            const low = share < 0.4;
            return (
              <div key={r.id} className={`tile${low ? ' low' : ''}`}>
                <div className="cap">{r.resourceType}</div>
                <div className="n">{fmtNum(r.availableQuantity)}</div>
                <div className="of">available of {fmtNum(r.totalQuantity)}</div>
                <Gauge share={share} warn={low} />
                <div className="meta"><span>{fmtNum(r.totalQuantity - r.availableQuantity)} allocated</span>
                  {r.totalQuantity === 0 ? <span className="lowtag">No stock yet</span> : low ? <span className="lowtag">▲ Low stock</span> : <span>{Math.round(share * 100)}% left</span>}</div>
              </div>
            );
          })}
        </div>

        <div className="lower">
          <div className="panel"><div className="ph"><span className="cap ink">Add stock</span></div>
            <form className="pb" onSubmit={save}>
              <ErrorBox error={error} />
              {msg && <div className="ok">{msg}</div>}
              <div className="rowf">
                <div><label className="lbl" htmlFor="rt">Resource type</label>
                  <select id="rt" className="inp" value={resourceId} onChange={(e) => setResourceId(e.target.value)}>
                    {resources.map((r) => <option key={r.id} value={r.id}>{r.resourceType}</option>)}
                  </select></div>
                <div><label className="lbl" htmlFor="qn">Quantity</label>
                  <input id="qn" className="inp" style={{ fontFamily: 'Bahnschrift, sans-serif' }} inputMode="numeric" placeholder="5,000" required
                    value={quantity} onChange={(e) => setQuantity(e.target.value.replace(/\D/g, '').slice(0, 6))} /></div>
                <button className="btn" disabled={busy || !quantity}>Save</button>
              </div>
              <p style={{ color: 'var(--mute)', fontSize: 13, marginTop: 12 }}>Adding stock increases both total and available quantity. Every change is logged.</p>
              {lowShare < 0.4 && (
                <div className="alertbox">
                  <div className="cap" style={{ color: 'var(--p2)' }}>Low stock alert</div>
                  <div style={{ marginTop: 4 }}>{lowest.resourceType}: <b>{Math.round(lowShare * 100)}%</b> of capacity left ({fmtNum(lowest.availableQuantity)} of {fmtNum(lowest.totalQuantity)}).
                    {p1 > 0 && <> {words[p1] || p1} P1 incident{p1 > 1 ? 's are' : ' is'} active — consider requesting supply from the state warehouse.</>}</div>
                </div>
              )}
            </form></div>

          <div className="panel"><div className="ph"><span className="cap ink">Recent stock changes</span></div>
            <table>
              <thead><tr><th>Time</th><th>Resource</th><th>Change</th><th>By</th></tr></thead>
              <tbody>{history.slice(0, 8).map((h, k) => (
                <tr key={k}><td className="m" style={{ fontSize: 13 }}>{fmtShort(h.at)}</td><td>{h.resourceType}</td>
                  <td className="num" style={{ textAlign: 'left', color: h.change > 0 ? 'var(--p3)' : undefined }}>{h.change > 0 ? '+' : '−'}{fmtNum(Math.abs(h.change))}</td>
                  <td>{h.by}</td></tr>))}</tbody>
            </table>
            {history.length === 0 && <div className="empty">No changes yet.</div>}
          </div>
        </div>
      </div>
    </>
  );
}
