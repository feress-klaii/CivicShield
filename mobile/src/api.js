// Android emulator -> host machine is 10.0.2.2. A real phone needs your PC's LAN IP (see .env).
import { Platform } from 'react-native';

export const BASE = Platform.OS === 'web'
  ? process.env.EXPO_PUBLIC_API_URL_WEB || 'http://localhost:8084'
  : process.env.EXPO_PUBLIC_API_URL || 'http://10.0.2.2:8080';
export const hooks = { onUnauthorized: null };
let token = null;
export const setToken = (t) => { token = t; };

export async function api(path, { method = 'GET', body } = {}) {
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 15000);
  try {
    const res = await fetch(BASE + path, {
      method, signal: ctl.signal,
      headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      body: body ? JSON.stringify(body) : undefined,
    });
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch { /* non-JSON body */ }
    if (!res.ok) {
      if (res.status === 401 && token && hooks.onUnauthorized) hooks.onUnauthorized();
      const detail = data?.details?.[0] ? `${data.details[0].field}: ${data.details[0].message}` : '';
      throw Object.assign(new Error(detail || data?.message || `Request failed (${res.status})`), { status: res.status, code: data?.code });
    }
    return data;
  } catch (e) {
    if (e.name === 'AbortError') throw new Error('The server took too long to respond.');
    if (e.message === 'Network request failed') throw new Error(`Can’t reach the server at ${BASE}. Is the gateway running?`);
    throw e;
  } finally { clearTimeout(timer); }
}
const arr = (j) => (Array.isArray(j) ? j : j?.content || []);
export const listReports = async () => arr(await api('/api/v1/reports?page=0&size=100'));
export const createReport = (b) => api('/api/v1/reports', { method: 'POST', body: b });
export const listIncidents = async () => arr(await api('/api/v1/incidents?page=0&size=100'));
export const listNotifications = async () => arr(await api('/api/v1/notifications?page=0&size=100'));
export const markNotificationRead = (id) => api(`/api/v1/notifications/${id}/read`, { method: 'PATCH' });
export const listUsers = async () => arr(await api('/api/v1/users?page=0&size=100'));
export const updateUserRole = (id, role) => api(`/api/v1/users/${id}/role`, { method: 'PATCH', body: { role } });
export const setIncidentStatus = (id, status, note) => api(`/api/v1/incidents/${id}/status`, { method: 'PATCH', body: { status, ...(note ? { note } : {}) } });
export const approveWorkOrder = (id) => api(`/api/v1/incidents/${id}/work-order/approve`, { method: 'POST' });
export const retryWorkOrder = (id) => api(`/api/v1/incidents/${id}/work-order`, { method: 'POST' });
