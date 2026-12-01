// Display helpers only. All data and rules (districts, severities, rates, priorities) come from the backend.
export const TYPE_LABEL = { Earthquake: 'Quake' }; // short label for the type picker
export const PRIORITY_NAME = { P1: 'Critical', P2: 'Moderate', P3: 'Low' };
export const PRIORITY_COLOR = { P1: 'var(--p1)', P2: 'var(--p2)', P3: 'var(--p3)' };
export const SEVERITY_COLOR = { Low: 'var(--p3)', Medium: 'var(--p2)', High: 'var(--p1)' };
export const pnum = (p) => p?.slice(1);
export const isFallback = (source) => /fallback/i.test(source || '');
