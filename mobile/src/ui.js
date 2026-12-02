import React, { useEffect, useState } from 'react';
import { View, Text, TextInput, Pressable, ScrollView, StyleSheet, useWindowDimensions, RefreshControl } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { C, MONO } from './theme';

export function Grid() {
  const { width, height } = useWindowDimensions(); const s = 88; const line = 'rgba(43,181,172,0.07)';
  return (
    <View pointerEvents="none" style={StyleSheet.absoluteFill}>
      <View style={{ position: 'absolute', left: -260, bottom: -260, width: 560, height: 560, borderRadius: 280, backgroundColor: 'rgba(43,181,172,0.10)' }} />
      {Array.from({ length: Math.ceil(width / s) }).map((_, i) => <View key={'v' + i} style={{ position: 'absolute', left: i * s, top: 0, bottom: 0, width: 1, backgroundColor: line }} />)}
      {Array.from({ length: Math.ceil(height / s) }).map((_, i) => <View key={'h' + i} style={{ position: 'absolute', top: i * s, left: 0, right: 0, height: 1, backgroundColor: line }} />)}
    </View>
  );
}
export function Screen({ children, scroll = true, refreshing, onRefresh, grid = true }) {
  return (
    <View style={{ flex: 1, backgroundColor: C.ink }}>
      {grid && <Grid />}
      <SafeAreaView style={{ flex: 1 }}>
        {scroll ? <ScrollView keyboardShouldPersistTaps="handled" contentContainerStyle={{ width: '100%', maxWidth: 1140, alignSelf: 'center', padding: 20, paddingBottom: 60 }}
          refreshControl={onRefresh ? <RefreshControl refreshing={!!refreshing} onRefresh={onRefresh} tintColor={C.teal} /> : undefined}>{children}</ScrollView> : children}
      </SafeAreaView>
    </View>
  );
}
export const Card = ({ children, style }) => <View style={[{ backgroundColor: C.card, borderColor: C.line, borderWidth: 1, borderRadius: 14, padding: 24, marginBottom: 16 }, style]}>{children}</View>;
export function Btn({ title, onPress, ghost, small, disabled, style }) {
  return (
    <Pressable onPress={onPress} disabled={disabled} style={({ pressed }) => [{ backgroundColor: ghost ? 'transparent' : C.orange, borderColor: ghost ? C.line : C.orange, borderWidth: 1, borderRadius: 10, paddingVertical: small ? 7 : 14, paddingHorizontal: small ? 12 : 26, alignItems: 'center', opacity: disabled ? 0.5 : pressed ? 0.85 : 1 }, style]}>
      <Text style={{ color: ghost ? C.teal : C.ink, fontWeight: '700', fontSize: small ? 12 : 16 }}>{title}</Text>
    </Pressable>
  );
}
export function Nav({ user, onHome, onSignOut }) {
  return (
    <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', paddingVertical: 20 }}>
      <Pressable onPress={onHome} disabled={!onHome}>
        <Text style={{ color: C.snow, fontSize: 20, fontWeight: '600' }}>CivicShield</Text>
      </Pressable>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
        {user ? (
          <>
            <Text style={{ color: C.mist, fontSize: 14 }}>{user.email} · {user.role}</Text>
            <Btn title="Sign out" ghost onPress={onSignOut} style={{ paddingVertical: 9, paddingHorizontal: 16 }} />
          </>
        ) : (
          <Btn title="Home" ghost onPress={onHome} style={{ paddingVertical: 9, paddingHorizontal: 16 }} />
        )}
      </View>
    </View>
  );
}
export const Field = (p) => (
  <View style={{ marginTop: 12 }}>
    <Text style={{ color: C.mist, fontSize: 13, marginBottom: 6 }}>{p.label}</Text>
    <TextInput placeholderTextColor="#5f7a90" autoCapitalize="none" {...p} style={[{ backgroundColor: C.ink, color: C.white, borderColor: C.line, borderWidth: 1, borderRadius: 8, padding: 12, fontSize: 15 }, p.multiline && { minHeight: 100, textAlignVertical: 'top' }]} />
  </View>
);
export const Err = ({ text }) => (text ? <Text style={{ color: C.orange, marginTop: 10 }}>{text}</Text> : null);
export const Chip = ({ label, color = C.teal }) => <View style={{ borderColor: color, borderWidth: 1, borderRadius: 99, paddingHorizontal: 9, paddingVertical: 3, alignSelf: 'flex-start' }}><Text style={{ color, fontSize: 11, fontFamily: MONO }}>{label}</Text></View>;
export function Typewriter({ text, onDone, style }) {
  const [n, setN] = useState(0);
  useEffect(() => { if (n >= text.length) { onDone && onDone(); return; } const t = setTimeout(() => setN(n + 1), 55); return () => clearTimeout(t); }, [n, onDone, text.length]);
  return <Text style={style}>{text.slice(0, n)}<Text style={{ color: C.orange }}>▌</Text></Text>;
}
export const fmt = (d) => new Date(d).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' });
export const short = (id) => String(id || '').slice(0, 8);
export function analysis(r, staff) {
  const f = r.flags || [];
  if (!f.length) return [{ label: staff ? 'CLEAR' : 'Checked · clear', color: C.teal }];
  return f.map((x) => x === 'DUPLICATE' ? { label: staff ? `DUPLICATE→${short(r.duplicateOfReportId)}` : 'Duplicate', color: C.orange }
    : x === 'ABUSE_SUSPECTED' ? { label: staff ? 'REVIEW' : 'Flagged for review', color: '#ffb3a1' }
    : { label: staff ? 'UNCHECKED' : 'Still unchecked', color: C.mist });
}
