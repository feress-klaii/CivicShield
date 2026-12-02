import React, { createContext, useContext, useEffect, useState } from 'react';
import * as SecureStore from 'expo-secure-store';
import { api, setToken, hooks } from './api';
const Ctx = createContext(null);
export const useAuth = () => useContext(Ctx);
const KEY = 'cs_session';

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [ready, setReady] = useState(false);
  const clear = async () => { setToken(null); setUser(null); try { await SecureStore.deleteItemAsync(KEY); } catch {} };
  useEffect(() => {
    hooks.onUnauthorized = clear; // JWTs are short-lived (15 min by default)
    (async () => {
      try { const s = await SecureStore.getItemAsync(KEY); if (s) { const u = JSON.parse(s); setToken(u.token); setUser(u); } } catch {}
      setReady(true);
    })();
  }, []);
  const login = async (email, password) => {
    const r = await api('/api/v1/auth/login', { method: 'POST', body: { email, password } });
    const u = { token: r.accessToken, userId: r.userId, email: r.email, role: r.role };
    setToken(u.token); setUser(u);
    try { await SecureStore.setItemAsync(KEY, JSON.stringify(u)); } catch {}
  };
  const register = async (f) => { await api('/api/v1/auth/register', { method: 'POST', body: f }); await login(f.email, f.password); };
  return <Ctx.Provider value={{ user, ready, login, register, logout: clear }}>{children}</Ctx.Provider>;
}
