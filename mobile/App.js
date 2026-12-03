import React, { useState } from 'react';
import { ActivityIndicator, View, StatusBar } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { AuthProvider, useAuth } from './src/auth';
import Landing from './src/screens/Landing';
import Auth from './src/screens/Auth';
import Citizen from './src/screens/Citizen';
import Staff, { Admin } from './src/screens/Staff';
import { C } from './src/theme';

function Root() {
  const { user, ready } = useAuth();
  const [started, setStarted] = useState(false);
  if (!ready) return <View style={{ flex: 1, backgroundColor: C.ink, justifyContent: 'center' }}><ActivityIndicator color={C.teal} /></View>;
  if (!started && !user) return <Landing onStart={() => setStarted(true)} />;   // landing -> Report an issue
  if (!user) return <Auth onBack={() => setStarted(false)} />;                    // -> sign in / register
  if (user.role === 'CITIZEN') return <Citizen />;
  return user.role === 'ADMIN' ? <Admin /> : <Staff />;
}
export default function App() {
  return <SafeAreaProvider><StatusBar barStyle="light-content" /><AuthProvider><Root /></AuthProvider></SafeAreaProvider>;
}
