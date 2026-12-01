// REST client for the Spring Boot backend (report Table 4.3). Every request after login carries the JWT.
const BASE = (import.meta.env.VITE_API_URL || 'http://localhost:8080').replace(/\/$/, '');
let token = null;
let onUnauthorized = () => {};

export class ApiError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

async function request(method, path, body) {
  let res;
  try {
    res = await fetch(BASE + path, {
      method,
      headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(0, `Cannot reach the server at ${BASE}. Is the backend running?`);
  }
  const data = res.status === 204 ? null : await res.json().catch(() => null);
  if (res.status === 401 && token) onUnauthorized(); // session expired or account disabled
  if (!res.ok) throw new ApiError(res.status, data?.message || `Request failed (${res.status}).`);
  return data;
}

export const api = {
  baseUrl: BASE,
  setSession(s) { token = s?.token ?? null; },
  onUnauthorized(fn) { onUnauthorized = fn; },

  login: ({ username, password, role }) => request('POST', '/api/auth/login', { username, password, role }),
  me: () => request('GET', '/api/auth/me'),
  changePassword: (currentPassword, newPassword) => request('POST', '/api/auth/change-password', { currentPassword, newPassword }),
  meta: () => request('GET', '/api/meta'),

  listIncidents: ({ status = 'ACTIVE', district = '' } = {}) =>
    request('GET', `/api/incidents?status=${status}${district ? `&district=${encodeURIComponent(district)}` : ''}`),
  getIncident: (id) => request('GET', `/api/incidents/${id}`),
  createIncident: (data) => request('POST', '/api/incidents', data),
  updateIncident: (id, data) => request('PUT', `/api/incidents/${id}`, data),
  incidentUpdates: (id) => request('GET', `/api/incidents/${id}/updates`),
  resolveIncident: (id) => request('PATCH', `/api/incidents/${id}/resolve`),
  verifyPriority: (id, priority, reason) => request('PUT', `/api/incidents/${id}/priority`, { priority, reason }),
  predict: (data) => request('POST', '/api/predict', data),

  listResources: () => request('GET', '/api/resources'),
  addStock: ({ resourceId, quantity }) => request('POST', '/api/resources', { resourceId, quantity }),
  addResourceType: (data) => request('POST', '/api/resources/types', data),
  updateRate: (id, data) => request('PUT', `/api/resources/${id}/rate`, data),
  stockHistory: () => request('GET', '/api/resources/history'),

  allocate: (payload) => request('POST', '/api/allocations', payload),
  listAllocations: (incidentId) => request('GET', incidentId ? `/api/allocations/${incidentId}` : '/api/allocations'),

  listUsers: () => request('GET', '/api/users'),
  createUser: (data) => request('POST', '/api/users', data),
  updateUser: (id, data) => request('PATCH', `/api/users/${id}`, data),
  updateSeverity: (name, multiplier) => request('PUT', `/api/settings/severity/${name}`, { multiplier }),

  modelStatus: () => request('GET', '/api/model'),
  retrainModel: () => request('POST', '/api/model/retrain'),
  activateModel: (version) => request('POST', `/api/model/versions/${version}/activate`),
};
