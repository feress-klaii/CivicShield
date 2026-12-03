import React, { useCallback, useEffect, useState } from 'react';
import { View, Text, Pressable, useWindowDimensions } from 'react-native';
import * as Location from 'expo-location';
import { Screen, Nav, Card, Field, Btn, Err, Chip, fmt, short } from '../ui';
import { C, CATS, MONO } from '../theme';
import { listReports, createReport, listNotifications, markNotificationRead } from '../api';
import { useAuth } from '../auth';
import MapPicker from '../components/MapPicker';

export default function Citizen() {
  const { user, logout } = useAuth();
  const [cat, setCat] = useState('POTHOLE'); const [desc, setDesc] = useState(''); const [pin, setPin] = useState(null);
  const [categoryOpen, setCategoryOpen] = useState(false);
  const [err, setErr] = useState(''); const [busy, setBusy] = useState(false); const [done, setDone] = useState(null);
  const [reports, setReports] = useState([]); const [refreshing, setRefreshing] = useState(false);
  const [notifications, setNotifications] = useState([]); const [notificationErr, setNotificationErr] = useState('');
  const { width } = useWindowDimensions();
  const wide = width > 800;
  const load = useCallback(async () => {
    setRefreshing(true);
    const [reportResult, notificationResult] = await Promise.allSettled([listReports(), listNotifications()]);
    if (reportResult.status === 'fulfilled') { setReports(reportResult.value); setErr(''); }
    else setErr(reportResult.reason.message);
    if (notificationResult.status === 'fulfilled') { setNotifications(notificationResult.value); setNotificationErr(''); }
    else setNotificationErr(notificationResult.reason.message);
    setRefreshing(false);
  }, []);
  useEffect(() => {
    let active = true;
    Promise.allSettled([listReports(), listNotifications()]).then(([reportResult, notificationResult]) => {
      if (!active) return;
      if (reportResult.status === 'fulfilled') { setReports(reportResult.value); setErr(''); }
      else setErr(reportResult.reason.message);
      if (notificationResult.status === 'fulfilled') { setNotifications(notificationResult.value); setNotificationErr(''); }
      else setNotificationErr(notificationResult.reason.message);
    });
    return () => { active = false; };
  }, []);

  const place = (c) => setPin(c);
  const locate = async () => {
    setErr('');
    try {
      const { status } = await Location.requestForegroundPermissionsAsync();
      if (status !== 'granted') return setErr('Location permission denied. Click the map to place a pin instead.');
      const p = await Location.getCurrentPositionAsync({});
      place({ latitude: p.coords.latitude, longitude: p.coords.longitude });
    } catch (e) {
      setErr(`Could not get your location: ${e.message}`);
    }
  };
  const submit = async () => {
    if (!desc.trim()) return setErr('Please describe the issue.');
    if (!pin) return setErr('Please choose a location.');
    setErr(''); setBusy(true);
    try { const r = await createReport({ category: cat, description: desc.trim(), latitude: pin.latitude, longitude: pin.longitude }); setDone(r); setDesc(''); setPin(null); load(); }
    catch (e) { setErr(e.message); }
    setBusy(false);
  };
  return (
    <Screen refreshing={refreshing} onRefresh={load}>
      <Nav user={user} onSignOut={logout} />
      <Text style={{ color: C.white, fontSize: 30, fontWeight: '700', marginBottom: 6 }}>Report an issue</Text>
      <Text style={{ color: C.mist, fontSize: 14, marginBottom: 16 }}>Tell us what’s wrong and where. We’ll check it and pass it to the city.</Text>

      <View style={{ flexDirection: wide ? 'row' : 'column', alignItems: 'flex-start', gap: 20 }}>
        <View style={{ flex: wide ? 1 : undefined, width: wide ? undefined : '100%', minWidth: 0 }}>
          {done ? (
            <Card style={{ marginBottom: 0, borderColor: C.teal }}>
              <Text style={{ color: C.white, fontSize: 18, fontWeight: '700', marginBottom: 6 }}>Report received ✓</Text>
              <Text style={{ color: C.mist, fontSize: 14, marginBottom: 14 }}>Thank you. Keep this ID to follow your report:</Text>
              <Text selectable style={{ color: C.teal, fontFamily: MONO, fontSize: 15, fontWeight: '500' }}>{done.id}</Text>
              <Chip label={done.statusAvailable ? `Status · ${done.status}` : 'Status unavailable'} />
              <Btn title="Report another issue" onPress={() => setDone(null)} />
            </Card>
          ) : (
            <Card style={{ marginBottom: 0 }}>
              <Text style={{ color: C.teal, fontSize: 18, fontWeight: '700', marginBottom: 8 }}>New report</Text>
              <Text style={{ color: C.mist, fontSize: 13, marginTop: 14, marginBottom: 6 }}>Issue type</Text>
              <Pressable
                accessibilityRole="button"
                accessibilityState={{ expanded: categoryOpen }}
                onPress={() => setCategoryOpen(!categoryOpen)}
                style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', backgroundColor: C.ink, borderColor: C.line, borderWidth: 1, borderRadius: 8, padding: 11 }}
              >
                <Text style={{ color: C.white, fontSize: 15 }}>{CATS[cat]}</Text>
                <Text style={{ color: C.mist }}>⌄</Text>
              </Pressable>
              {categoryOpen && (
                <View style={{ backgroundColor: C.ink, borderColor: C.line, borderWidth: 1, borderRadius: 8, marginTop: 4, overflow: 'hidden' }}>
                  {Object.entries(CATS).map(([key, label]) => (
                    <Pressable key={key} onPress={() => { setCat(key); setCategoryOpen(false); }} style={{ padding: 10, backgroundColor: cat === key ? 'rgba(43,181,172,0.12)' : 'transparent' }}>
                      <Text style={{ color: cat === key ? C.teal : C.snow }}>{label}</Text>
                    </Pressable>
                  ))}
                </View>
              )}
              <Field label="Description" value={desc} onChangeText={setDesc} multiline maxLength={1000} autoCapitalize="sentences" placeholder="What did you see?" />
              <Text style={{ color: C.mist, fontSize: 13, marginTop: 14, marginBottom: 6 }}>Location</Text>
              <MapPicker value={pin} onChange={place} />
              <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginTop: 8, gap: 8, flexWrap: 'wrap' }}>
                <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 12 }}>{pin ? `${pin.latitude.toFixed(5)}, ${pin.longitude.toFixed(5)}` : 'Click the map to drop a pin'}</Text>
                <Btn title="Use my location" ghost small onPress={locate} />
              </View>
              <Err text={err} />
              <Btn title={busy ? 'Submitting…' : 'Submit report'} onPress={submit} disabled={busy} style={{ width: '100%', marginTop: 8 }} />
            </Card>
          )}
        </View>

        <View style={{ flex: wide ? 1 : undefined, width: wide ? undefined : '100%', minWidth: 0 }}>
          <Card>
            <Text style={{ color: C.teal, fontSize: 18, fontWeight: '700', marginBottom: 6 }}>Notifications</Text>
            {!!notificationErr && <Err text={notificationErr} />}
            {!notifications.length && !notificationErr ? (
              <Text style={{ color: C.mist, fontSize: 14, marginTop: 8 }}>No status updates yet.</Text>
            ) : notifications.map((notification) => (
              <View key={notification.id} style={{ borderTopWidth: 1, borderColor: C.line, paddingVertical: 12, flexDirection: 'row', alignItems: 'center', gap: 10 }}>
                <View style={{ flex: 1 }}>
                  <Text style={{ color: C.snow, fontSize: 14, fontWeight: notification.isRead ? '400' : '700' }}>{notification.title}</Text>
                  <Text style={{ color: C.mist, fontSize: 13, marginTop: 4 }}>{notification.message}</Text>
                  <Text style={{ color: C.mist, fontSize: 11, marginTop: 4 }}>{fmt(notification.createdAt)}</Text>
                </View>
                {!notification.isRead && <Btn title="Mark read" ghost small onPress={async () => {
                  try { await markNotificationRead(notification.id); await load(); }
                  catch (e) { setNotificationErr(e.message); }
                }} />}
              </View>
            ))}
          </Card>
          <Card style={{ marginBottom: 0 }}>
            <Text style={{ color: C.teal, fontSize: 18, fontWeight: '700', marginBottom: 6 }}>My reports</Text>
            <Text style={{ color: C.mist, fontSize: 14, marginBottom: 6 }}>{reports.length} submitted</Text>
            {!reports.length ? (
              <Text style={{ color: C.mist, fontSize: 14, marginTop: 12 }}>Nothing yet. Your first report will show up here.</Text>
            ) : reports.map((r) => (
              <View key={r.id} style={{ borderTopWidth: 1, borderColor: C.line, paddingVertical: 12, flexDirection: 'row', alignItems: 'center', gap: 10, flexWrap: wide ? 'nowrap' : 'wrap' }}>
                <View style={{ flex: 1.1, minWidth: 90 }}>
                  <Text style={{ color: C.snow, fontSize: 14 }}>{CATS[r.category] || r.category}</Text>
                  <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 12, marginTop: 3 }}>#{short(r.id)}</Text>
                </View>
                <Text style={{ flex: 1, minWidth: 100, color: C.mist, fontSize: 13 }}>{fmt(r.createdAt)}</Text>
                <View style={{ flex: 1.2, minWidth: 110 }}>
                  <Chip label={r.statusAvailable ? `Status · ${r.status}` : 'Status unavailable'} />
                </View>
              </View>
            ))}
          </Card>
        </View>
      </View>
    </Screen>
  );
}
