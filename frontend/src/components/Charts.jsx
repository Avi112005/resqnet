import { useEffect, useRef } from 'react';
import {
  BarController, BarElement, CategoryScale, Chart, Legend, LinearScale, LineController, LineElement, PointElement, Tooltip,
} from 'chart.js';
import { fmtShort } from '../lib/format.js';

Chart.register(BarController, BarElement, LineController, LineElement, PointElement, CategoryScale, LinearScale, Legend, Tooltip);
Chart.defaults.font.family = '"Segoe UI Variable Text", "Segoe UI", system-ui, sans-serif';
Chart.defaults.color = '#6d6a63';
Chart.defaults.borderColor = '#ebe5d8';

const PRIORITY = [['P1', '#d7263d'], ['P2', '#e8963a'], ['P3', '#2a9d8f']];
const SERIES = ['#16191d', '#2b4c7e', '#e8963a', '#2a9d8f', '#d7263d', '#8d6a2a', '#7a5fa8'];

function useChart(config, deps) {
  const ref = useRef(null);
  useEffect(() => {
    const chart = new Chart(ref.current, config());
    return () => chart.destroy();
  }, deps); // eslint-disable-line react-hooks/exhaustive-deps
  return ref;
}

/** Active incidents per disaster type, stacked by AI priority. */
export function IncidentsByType({ incidents, types }) {
  const ref = useChart(() => ({
    type: 'bar',
    data: {
      labels: types,
      datasets: PRIORITY.map(([p, color]) => ({
        label: p, backgroundColor: color, borderRadius: 0, barPercentage: 0.7,
        data: types.map((t) => incidents.filter((i) => i.disasterType === t && i.priority === p).length),
      })),
    },
    options: {
      indexAxis: 'y', responsive: true, maintainAspectRatio: false, animation: false,
      scales: { x: { stacked: true, beginAtZero: true, ticks: { precision: 0 } }, y: { stacked: true, grid: { display: false } } },
      plugins: { legend: { position: 'bottom', labels: { boxWidth: 10, boxHeight: 10 } } },
    },
  }), [incidents, types]);
  return <div style={{ height: 230 }}><canvas ref={ref} role="img" aria-label="Active incidents by disaster type and priority" /></div>;
}

/**
 * Stock left (% of capacity) for each resource over the last `hours`, rebuilt hour by hour from the
 * stock history (additions and allocations) working back from today's levels.
 */
export function StockTrend({ resources, history, hours = 72 }) {
  const ref = useChart(() => {
    const now = Date.now();
    const points = Array.from({ length: hours + 1 }, (_, k) => now - (hours - k) * 3600e3);
    const datasets = resources.map((r, idx) => {
      const events = history.filter((h) => h.resourceType === r.resourceType).map((h) => ({ t: new Date(h.at).getTime(), c: h.change }));
      const data = points.map((t) => {
        let available = r.availableQuantity, total = r.totalQuantity;
        for (const e of events) if (e.t > t) { available -= e.c; if (e.c > 0) total -= e.c; }
        return total > 0 ? Math.round((available / total) * 1000) / 10 : null;
      });
      return { label: r.resourceType, data, borderColor: SERIES[idx % SERIES.length], backgroundColor: SERIES[idx % SERIES.length],
        borderWidth: 2, pointRadius: 0, stepped: true, spanGaps: false };
    });
    return {
      type: 'line',
      data: { labels: points.map((t) => fmtShort(t)), datasets },
      options: {
        responsive: true, maintainAspectRatio: false, animation: false, interaction: { mode: 'index', intersect: false },
        scales: {
          y: { min: 0, max: 100, ticks: { callback: (v) => `${v}%` } },
          x: { grid: { display: false }, ticks: { maxRotation: 0, autoSkip: true, maxTicksLimit: 7 } },
        },
        plugins: {
          legend: { position: 'bottom', labels: { boxWidth: 10, boxHeight: 10 } },
          tooltip: { callbacks: { label: (c) => `${c.dataset.label}: ${c.parsed.y ?? '–'}%` } },
        },
      },
    };
  }, [resources, history, hours]);
  return <div style={{ height: 230 }}><canvas ref={ref} role="img" aria-label="Stock left over the last 72 hours" /></div>;
}
