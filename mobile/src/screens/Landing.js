import React, { useCallback, useState } from 'react';
import { Platform, Text, View, useWindowDimensions } from 'react-native';
import { Screen, Nav, Btn, Typewriter } from '../ui';
import { C, MONO } from '../theme';

function ShieldMark({ size }) {
  const width = size * 1.22 * (140 / 180);
  const height = size * 1.02;

  if (Platform.OS === 'web') {
    return (
      <svg
        viewBox="0 0 140 180"
        aria-hidden="true"
        style={{ width, height, marginBottom: size * 0.2, marginLeft: size * 0.03, flexShrink: 0 }}
      >
        <path d="M116 8V96C116 132 96 150 70 166C44 150 24 132 24 96V74H116" fill="none" stroke={C.orange} strokeWidth="26" strokeLinejoin="miter" />
      </svg>
    );
  }

  const stroke = height * (26 / 180);
  const diagonalWidth = Math.hypot(width * (46 / 140), height * (70 / 180));
  const diagonalStyle = { position: 'absolute', width: diagonalWidth, height: stroke, backgroundColor: C.orange };

  return (
    <View style={{ width, height, marginBottom: size * 0.2, marginLeft: size * 0.03 }}>
      <View style={{ position: 'absolute', left: width * (116 / 140) - stroke / 2, top: height * (8 / 180), width: stroke, height: height * (88 / 180), backgroundColor: C.orange }} />
      <View style={{ position: 'absolute', left: width * (24 / 140), top: height * (74 / 180) - stroke / 2, width: width * (92 / 140), height: stroke, backgroundColor: C.orange }} />
      <View style={{ position: 'absolute', left: width * (24 / 140) - stroke / 2, top: height * (74 / 180), width: stroke, height: height * (22 / 180), backgroundColor: C.orange }} />
      <View style={[diagonalStyle, { left: width * (93 / 140) - diagonalWidth / 2, top: height * (131 / 180) - stroke / 2, transform: [{ rotate: `${Math.atan2(height * (70 / 180), -width * (46 / 140))}rad` }] }]} />
      <View style={[diagonalStyle, { left: width * (47 / 140) - diagonalWidth / 2, top: height * (131 / 180) - stroke / 2, transform: [{ rotate: `${Math.atan2(-height * (70 / 180), -width * (46 / 140))}rad` }] }]} />
    </View>
  );
}

function Wordmark({ size }) {
  const letterStyle = {
    color: C.snow,
    fontSize: size,
    lineHeight: size * 1.04,
    fontWeight: '600',
    letterSpacing: 0,
  };
  const dotSize = size * 0.16;

  return (
    <View accessibilityLabel="CivicShield" style={{ flexDirection: 'row', alignItems: 'flex-end' }}>
      <Text style={letterStyle}>Civ</Text>
      <View style={{ position: 'relative' }}>
        <Text style={letterStyle}>ı</Text>
        <View style={{ position: 'absolute', top: size * 0.1, left: '50%', width: dotSize, height: dotSize, marginLeft: -dotSize / 2, borderRadius: dotSize / 2, backgroundColor: C.teal, shadowColor: C.teal, shadowOpacity: 0.8, shadowRadius: size * 0.14 }} />
      </View>
      <Text style={letterStyle}>cShiel</Text>
      <ShieldMark size={size * 0.75} />
    </View>
  );
}

export default function Landing({ onStart }) {
  const { width } = useWindowDimensions();
  const size = Math.min(190, width * 0.14, Math.max(36, (width - 40) / 6.7));
  const [done, setDone] = useState(false);
  const finishTyping = useCallback(() => setDone(true), []);

  return (
    <Screen scroll={false}>
      <View style={{ flex: 1, width: '100%', maxWidth: 1140, alignSelf: 'center', paddingHorizontal: 20 }}>
        <Nav onHome={() => {}} />
        <View style={{ flex: 1, justifyContent: 'center', alignItems: 'center', paddingBottom: 60, gap: 26 }}>
          <Wordmark size={size} />
          <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 13, letterSpacing: 4.5, textTransform: 'uppercase', textAlign: 'center' }}>
            [ Civic issue reporting ]
          </Text>
          <View style={{ minHeight: 42, justifyContent: 'center' }}>
            <Typewriter text="Report. We correlate it. The city acts." onDone={finishTyping} style={{ color: C.teal, fontFamily: MONO, fontSize: Math.min(28, Math.max(18, width * 0.034)), textAlign: 'center' }} />
          </View>
          <View style={{ opacity: done ? 1 : 0, transform: [{ translateY: done ? 0 : 10 }], alignItems: 'center' }} pointerEvents={done ? 'auto' : 'none'}>
            <Btn title="Report an Issue" onPress={onStart} />
            <Text style={{ color: C.mist, fontFamily: MONO, fontSize: 11, marginTop: 10 }}></Text>
          </View>
        </View>
      </View>
    </Screen>
  );
}
