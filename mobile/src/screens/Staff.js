import React, { useCallback, useEffect, useState } from 'react';
import { View, Text, ScrollView, Pressable } from 'react-native';
import { Screen, Nav, Card, Btn, Chip, analysis, fmt, short } from '../ui';
import { C, MONO } from '../theme';
import { listReports, listIncidents, listUsers, updateUserRole, setIncidentStatus, approveWorkOrder, retryWorkOrder } from '../api';
import { useAuth } from '../auth';

const mono = { fontFamily: MONO, fontSize: 11.5, color: C.snow };
const statuses = ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'];

function StaffDashboard({ adminMode = false }) {
  const { user, logout } = useAuth();
  const [reports, setReports] = useState([]); const [inc, setInc] = useState([]); const [users, setUsers] = useState([]);
  const [refreshing, setRefreshing] = useState(false); const [msg, setMsg] = useState('');
  const [filter, setFilter] = useState(''); const [filterOpen, setFilterOpen] = useState(false); const [statusOpen, setStatusOpen] = useState(null); const [userRoleOpen, setUserRoleOpen] = useState(null);
  const fetchDashboard = useCallback(() => Promise.all([
    listReports(), listIncidents(), adminMode ? listUsers() : Promise.resolve([]),
  ]), [adminMode]);
  const load = useCallback(async () => {
    setRefreshing(true);
    try {
      const [nextReports, nextIncidents, nextUsers] = await fetchDashboard();
      setReports(nextReports); setInc(nextIncidents); setUsers(nextUsers); setMsg('');
    } catch (e) { setMsg(e.message); }
    finally { setRefreshing(false); }
  }, [fetchDashboard]);
  useEffect(() => {
    let active = true;
    fetchDashboard().then(([nextReports, nextIncidents, nextUsers]) => {
      if (active) { setReports(nextReports); setInc(nextIncidents); setUsers(nextUsers); setMsg(''); }
    }).catch((e) => {
      if (active) setMsg(e.message);
    });
    return () => { active = false; };
  }, [fetchDashboard]);
  const act = async (fn) => { try { await fn(); await load(); } catch (e) { setMsg(e.message); } };
  const n = (f) => reports.filter((r) => (r.flags || []).includes(f)).length;
  const stats = [['Reports', reports.length], ['Active', inc.filter((i) => ['OPEN', 'IN_PROGRESS'].includes(i.status)).length], ['Duplicates', n('DUPLICATE')], ['Review', n('ABUSE_SUSPECTED')], ['Unchecked', n('UNCHECKED')]];
  const visibleReports = reports.filter((r) => !filter || (r.flags || []).includes(filter));

  return (
    <Screen refreshing={refreshing} onRefresh={load}>
      <Nav user={user} onSignOut={logout} />
      <Text style={{ color: C.white, fontFamily: MONO, fontSize: 20, fontWeight: '700', marginBottom: 4 }}>{adminMode ? 'Administration console' : 'Operations console'}</Text>
      <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 12 }}>[ {adminMode ? 'administrator' : 'municipal staff'} · {reports.length} reports in view ]</Text>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 10, marginVertical: 14 }}>
        {stats.map(([label, value]) => (
          <Card key={label} style={{ flexGrow: 1, minWidth: 130, padding: 14, marginBottom: 0, borderRadius: 6 }}>
            <Text style={{ color: C.white, fontFamily: MONO, fontSize: 24 }}>{value}</Text>
            <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 11, textTransform: 'uppercase', letterSpacing: 1 }}>{label}</Text>
          </Card>
        ))}
      </View>
      {!!msg && <Text style={{ color: C.orange, marginBottom: 8 }}>{msg}</Text>}

      {adminMode && (
        <Card style={{ padding: 14, borderRadius: 6 }}>
          <Text style={{ color: C.teal, fontFamily: MONO, fontSize: 13, fontWeight: '700', letterSpacing: 1, marginBottom: 8 }}>USER ACCESS</Text>
          <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 11, marginBottom: 10 }}>Assign CITIZEN, OPERATOR, or ADMIN access. Your own role is protected.</Text>
          {users.map((target) => (
            <View key={target.id} style={{ borderTopWidth: 1, borderColor: C.line, paddingVertical: 10, flexDirection: 'row', alignItems: 'center', gap: 10 }}>
              <View style={{ flex: 1, minWidth: 160 }}>
                <Text style={{ color: C.snow, fontSize: 13 }}>{target.firstName} {target.lastName}</Text>
                <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 11, marginTop: 3 }}>{target.email}</Text>
              </View>
              <Pressable
                disabled={target.id === user.userId}
                onPress={() => setUserRoleOpen(userRoleOpen === target.id ? null : target.id)}
                style={{ borderColor: C.line, borderWidth: 1, borderRadius: 6, paddingVertical: 6, paddingHorizontal: 9, opacity: target.id === user.userId ? 0.55 : 1 }}
              >
                <Text style={{ ...mono, color: C.teal }}>{target.role}{target.id === user.userId ? ' · YOU' : '  ⌄'}</Text>
              </Pressable>
              {userRoleOpen === target.id && target.id !== user.userId && (
                <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 5 }}>
                  {['CITIZEN', 'OPERATOR', 'ADMIN'].filter((role) => role !== target.role).map((role) => (
                    <Btn key={role} small ghost title={role} onPress={() => act(async () => {
                      await updateUserRole(target.id, role);
                      setUserRoleOpen(null);
                    })} />
                  ))}
                </View>
              )}
            </View>
          ))}
          {!users.length && <Text style={mono}>No users found.</Text>}
        </Card>
      )}

      <Card style={{ padding: 14, borderRadius: 6 }}>
        <Text style={{ color: C.teal, fontFamily: MONO, fontSize: 13, fontWeight: '700', letterSpacing: 1 }}>REPORTS</Text>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 10, marginVertical: 10, flexWrap: 'wrap' }}>
          <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 12 }}>filter</Text>
          <Pressable
            accessibilityRole="button"
            accessibilityState={{ expanded: filterOpen }}
            onPress={() => setFilterOpen(!filterOpen)}
            style={{ flexDirection: 'row', gap: 10, alignItems: 'center', backgroundColor: C.ink, borderColor: C.line, borderWidth: 1, borderRadius: 6, paddingVertical: 4, paddingHorizontal: 8 }}
          >
            <Text style={{ ...mono, fontSize: 12 }}>{filter || 'ALL'}</Text>
            <Text style={{ color: C.mist }}>⌄</Text>
          </Pressable>
        </View>
        {filterOpen && (
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginBottom: 10 }}>
            {['', 'DUPLICATE', 'ABUSE_SUSPECTED', 'UNCHECKED'].map((value) => (
              <Pressable key={value || 'ALL'} onPress={() => { setFilter(value); setFilterOpen(false); }} style={{ borderColor: filter === value ? C.teal : C.line, borderWidth: 1, borderRadius: 6, paddingVertical: 5, paddingHorizontal: 8 }}>
                <Text style={{ ...mono, fontSize: 11, color: filter === value ? C.teal : C.mist }}>{value || 'ALL'}</Text>
              </Pressable>
            ))}
          </View>
        )}
        <ScrollView horizontal showsHorizontalScrollIndicator>
          <View style={{ minWidth: 960 }}>
            <View style={{ flexDirection: 'row', borderBottomWidth: 1, borderColor: C.line, paddingVertical: 6 }}>
              {[
                ['ID', 82], ['Created', 150], ['Category', 130], ['Lat, Lng', 150],
                ['User', 180], ['Abuse', 110], ['Analysis', 180],
              ].map(([label, width]) => <Text key={label} style={{ width, color: C.mist, fontFamily: MONO, fontSize: 11, textTransform: 'uppercase', paddingHorizontal: 8 }}>{label}</Text>)}
            </View>
            {visibleReports.map((r) => (
              <View key={r.id} style={{ flexDirection: 'row', alignItems: 'center', minHeight: 38, borderBottomWidth: 1, borderColor: 'rgba(43,181,172,0.1)' }}>
                <Text style={{ ...mono, width: 82, color: C.teal, paddingHorizontal: 8 }}>{short(r.id)}</Text>
                <Text style={{ ...mono, width: 150, color: C.mist, paddingHorizontal: 8 }}>{fmt(r.createdAt)}</Text>
                <Text style={{ ...mono, width: 130, paddingHorizontal: 8 }}>{r.category}</Text>
                <Text style={{ ...mono, width: 150, paddingHorizontal: 8 }}>{r.latitude?.toFixed(4) ?? '—'}, {r.longitude?.toFixed(4) ?? '—'}</Text>
                <Text numberOfLines={1} style={{ ...mono, width: 180, paddingHorizontal: 8 }}>{r.userId || '—'}</Text>
                <View style={{ width: 110, paddingHorizontal: 8, flexDirection: 'row', alignItems: 'center' }}>
                  {r.abuseScore == null ? <Text style={mono}>—</Text> : (
                    <>
                      <View style={{ width: 42, height: 6, backgroundColor: C.ink, borderRadius: 3, marginRight: 6, overflow: 'hidden' }}>
                        <View style={{ width: `${Math.max(0, Math.min(100, r.abuseScore))}%`, height: '100%', backgroundColor: r.abuseScore >= 70 ? C.orange : C.teal }} />
                      </View>
                      <Text style={mono}>{r.abuseScore}</Text>
                    </>
                  )}
                </View>
                <View style={{ width: 180, paddingHorizontal: 8, flexDirection: 'row', flexWrap: 'wrap', gap: 4 }}>
                  {analysis(r, true).map((item) => <Chip key={item.label} {...item} />)}
                </View>
              </View>
            ))}
            {!visibleReports.length && <Text style={{ ...mono, color: C.mist, padding: 10 }}>No reports match this filter.</Text>}
          </View>
        </ScrollView>
      </Card>

      <Card style={{ padding: 14, borderRadius: 6 }}>
        <Text style={{ color: C.teal, fontFamily: MONO, fontSize: 13, fontWeight: '700', letterSpacing: 1, marginBottom: 8 }}>INCIDENTS</Text>
        <ScrollView horizontal showsHorizontalScrollIndicator>
          <View style={{ minWidth: 930 }}>
            <View style={{ flexDirection: 'row', borderBottomWidth: 1, borderColor: C.line, paddingVertical: 6 }}>
              {[
                ['Report', 100], ['Category', 150], ['Priority', 100], ['Status', 170], ['Work order', 190], ['Actions', 220],
              ].map(([label, width]) => <Text key={label} style={{ width, color: C.mist, fontFamily: MONO, fontSize: 11, textTransform: 'uppercase', paddingHorizontal: 8 }}>{label}</Text>)}
            </View>
            {inc.map((i) => (
              <View key={i.id} style={{ flexDirection: 'row', alignItems: 'center', minHeight: 44, borderBottomWidth: 1, borderColor: 'rgba(43,181,172,0.1)' }}>
                <Text style={{ ...mono, width: 100, color: C.teal, paddingHorizontal: 8 }}>{short(i.id)}</Text>
                <Text style={{ ...mono, width: 150, paddingHorizontal: 8 }}>{i.category}</Text>
                <Text style={{ ...mono, width: 100, color: C.orange, paddingHorizontal: 8 }}>{i.priority}</Text>
                <View style={{ width: 170, paddingHorizontal: 8 }}>
                  <Pressable onPress={() => setStatusOpen(statusOpen === i.id ? null : i.id)} style={{ backgroundColor: C.ink, borderColor: C.line, borderWidth: 1, borderRadius: 5, paddingVertical: 4, paddingHorizontal: 6 }}>
                    <Text style={{ ...mono, fontSize: 11 }}>{i.status}  ⌄</Text>
                  </Pressable>
                  {statusOpen === i.id && (
                    <View style={{ backgroundColor: C.ink, borderColor: C.line, borderWidth: 1, borderRadius: 5, marginTop: 3 }}>
                      {statuses.map((status) => (
                        <Pressable key={status} onPress={() => { setStatusOpen(null); act(() => setIncidentStatus(i.id, status)); }} style={{ padding: 6 }}>
                          <Text style={{ ...mono, fontSize: 11, color: status === i.status ? C.teal : C.snow }}>{status}</Text>
                        </Pressable>
                      ))}
                    </View>
                  )}
                </View>
                <Text style={{ ...mono, width: 190, color: C.mist, paddingHorizontal: 8 }}>
                  {i.workOrderState}{i.workOrderAttempts ? ` (${i.workOrderAttempts} tries)` : ''}
                </Text>
                <View style={{ width: 220, paddingHorizontal: 8, flexDirection: 'row', flexWrap: 'wrap', gap: 6 }}>
                  {i.workOrderState === 'AWAITING_REVIEW' && <Btn small title="Approve" onPress={() => act(() => approveWorkOrder(i.id))} />}
                  {i.workOrderState === 'AWAITING_REVIEW' && i.status === 'OPEN' && <Btn small ghost title="Close as spam" onPress={() => act(() => setIncidentStatus(i.id, 'CLOSED', 'Closed as spam by operator'))} />}
                  {i.workOrderState === 'PENDING_WORK_ORDER' && ['OPEN', 'IN_PROGRESS'].includes(i.status) && <Btn small ghost title="Retry" onPress={() => act(() => retryWorkOrder(i.id))} />}
                </View>
              </View>
            ))}
            {!inc.length && <Text style={{ ...mono, color: C.mist, padding: 10 }}>{msg ? 'Unable to load incidents.' : 'No incidents yet.'}</Text>}
          </View>
        </ScrollView>
      </Card>
    </Screen>
  );
}

export default function Staff() {
  return <StaffDashboard />;
}

export function Admin() {
  return <StaffDashboard adminMode />;
}
