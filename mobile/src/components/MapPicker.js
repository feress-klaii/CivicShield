import React, { useEffect, useRef } from 'react';
import MapView, { Marker } from 'react-native-maps';
import { TUNIS } from '../theme';

export default function MapPicker({ value, onChange }) {
  const map = useRef(null);

  useEffect(() => {
    if (value) {
      map.current?.animateToRegion({ ...value, latitudeDelta: 0.01, longitudeDelta: 0.01 }, 400);
    }
  }, [value]);

  return (
    <MapView
      ref={map}
      style={{ height: 230, borderRadius: 10 }}
      initialRegion={TUNIS}
      onPress={(event) => onChange(event.nativeEvent.coordinate)}
    >
      {value && <Marker coordinate={value} pinColor="#f28c28" />}
    </MapView>
  );
}
