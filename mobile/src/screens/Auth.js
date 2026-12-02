import React, { useState } from 'react';
import { Text, View, Pressable, useWindowDimensions } from 'react-native';
import { Screen, Nav, Card, Field, Btn, Err } from '../ui';
import { useAuth } from '../auth';
import { C } from '../theme';
export default function Auth({ onBack }) {
  const { login, register } = useAuth();
  const { width } = useWindowDimensions();
  const [reg, setReg] = useState(false);
  const [f, setF] = useState({ email: '', password: '', firstName: '', lastName: '' });
  const [err, setErr] = useState(''); const [busy, setBusy] = useState(false);
  const set = (k) => (v) => setF({ ...f, [k]: v });
  const go = async () => {
    setErr(''); setBusy(true);
    try {
      if (reg) await register({ ...f, email: f.email.trim() });
      else await login(f.email.trim(), f.password);
    }
    catch (e) { setErr(e.message); setBusy(false); }
  };
  return (
    <Screen>
      <Nav onHome={onBack} />
      <Card style={{ width: '100%', maxWidth: 420, alignSelf: 'center', marginTop: width > 800 ? 20 : 0, padding: 24 }}>
        <View style={{ flexDirection: 'row', gap: 6, marginBottom: 8 }}>
          {['Sign in', 'Register'].map((t, i) => (
            <Pressable key={t} onPress={() => { setReg(i === 1); setErr(''); }} style={{ flex: 1, paddingVertical: 10, borderBottomWidth: 2, borderColor: reg === (i === 1) ? C.teal : C.line }}>
              <Text style={{ color: reg === (i === 1) ? C.teal : C.mist, textAlign: 'center', fontWeight: '700', fontSize: 14 }}>{t}</Text>
            </Pressable>))}
        </View>
        <Text style={{ color: C.white, fontSize: 30, fontWeight: '700', marginTop: 8, marginBottom: 6 }}>{reg ? 'Create your account' : 'Welcome back'}</Text>
        <Text style={{ color: C.mist, fontSize: 14, marginBottom: 4 }}>{reg ? 'New accounts are citizens.' : 'Sign in to report and track issues.'}</Text>
        {reg && <><Field label="First name" value={f.firstName} onChangeText={set('firstName')} autoCapitalize="words" /><Field label="Last name" value={f.lastName} onChangeText={set('lastName')} autoCapitalize="words" /></>}
        <Field label="Email" value={f.email} onChangeText={set('email')} keyboardType="email-address" autoComplete="email" />
        <Field label="Password" value={f.password} onChangeText={set('password')} secureTextEntry />
        <Err text={err} />
        <Btn title={busy ? 'Please wait…' : reg ? 'Register' : 'Sign in'} onPress={go} disabled={busy} style={{ width: '100%', marginTop: 8 }} />
      </Card>
    </Screen>
  );
}
