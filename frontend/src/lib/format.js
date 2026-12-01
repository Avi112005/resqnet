const TZ = 'Asia/Kolkata';
const parts = (d, opts) => Object.fromEntries(new Intl.DateTimeFormat('en-GB', { timeZone: TZ, hour12: false, ...opts })
  .formatToParts(new Date(d)).map((p) => [p.type, p.value]));

export const fmtNum = (n) => Number(n ?? 0).toLocaleString('en-IN');

// "02 DEC 2026 · 09:20 IST"
export function fmtClock(d) {
  const p = parts(d, { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
  return `${p.day} ${p.month.toUpperCase()} ${p.year} · ${p.hour}:${p.minute} IST`;
}
// "02-12-2026 09:14"
export function fmtDateTime(d) {
  const p = parts(d, { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
  return `${p.day}-${p.month}-${p.year} ${p.hour}:${p.minute}`;
}
// "02-12 07:56"
export function fmtShort(d) {
  const p = parts(d, { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
  return `${p.day}-${p.month} ${p.hour}:${p.minute}`;
}
// "07:56"
export function fmtTime(d) {
  const p = parts(d, { hour: '2-digit', minute: '2-digit' });
  return `${p.hour}:${p.minute}`;
}
// "Tue · 02 Dec 2026" (also used as the day-group key)
export function fmtDay(d) {
  const p = parts(d, { weekday: 'short', day: '2-digit', month: 'short', year: 'numeric' });
  return `${p.weekday} · ${p.day} ${p.month} ${p.year}`;
}
// "6m", "3h", "2d"
export function fmtAge(d, now = Date.now()) {
  const m = Math.max(0, Math.round((now - new Date(d)) / 60000));
  if (m < 60) return `${m}m`;
  if (m < 60 * 24) return `${Math.floor(m / 60)}h`;
  return `${Math.floor(m / 1440)}d`;
}
export const incidentCode = (id) => `INC-${id}`;
