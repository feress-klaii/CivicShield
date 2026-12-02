import React from 'react';
import { C, TUNIS } from '../theme';

export default function MapPicker({ value, onChange }) {
  const longitudeSpan = TUNIS.longitudeDelta;
  const latitudeSpan = TUNIS.latitudeDelta;
  const x = value ? Math.max(0, Math.min(100, ((value.longitude - TUNIS.longitude) / longitudeSpan + 0.5) * 100)) : null;
  const y = value ? Math.max(0, Math.min(100, (0.5 - (value.latitude - TUNIS.latitude) / latitudeSpan) * 100)) : null;

  return React.createElement(
    'div',
    {
      role: 'application',
      'aria-label': 'Click to place a pin',
      tabIndex: 0,
      onClick: (event) => {
        const bounds = event.currentTarget.getBoundingClientRect();
        const mapX = Math.max(0, Math.min(1, (event.clientX - bounds.left) / bounds.width));
        const mapY = Math.max(0, Math.min(1, (event.clientY - bounds.top) / bounds.height));
        onChange({
          latitude: TUNIS.latitude + (0.5 - mapY) * latitudeSpan,
          longitude: TUNIS.longitude + (mapX - 0.5) * longitudeSpan,
        });
      },
      style: {
        position: 'relative',
        height: 260,
        borderRadius: 10,
        border: `1px solid ${C.line}`,
        overflow: 'hidden',
        cursor: 'crosshair',
        backgroundColor: '#0a2740',
        backgroundImage: 'linear-gradient(rgba(43,181,172,.18) 1px,transparent 1px),linear-gradient(90deg,rgba(43,181,172,.18) 1px,transparent 1px)',
        backgroundSize: '40px 40px',
      },
    },
    React.createElement(
      'svg',
      {
        viewBox: '0 0 400 260',
        preserveAspectRatio: 'none',
        'aria-hidden': 'true',
        style: { position: 'absolute', inset: 0, width: '100%', height: '100%', opacity: 0.5, pointerEvents: 'none' },
      },
      React.createElement('path', { d: 'M0 190C80 150 140 210 230 140S340 70 400 90', stroke: C.teal, strokeWidth: 3, fill: 'none' }),
      React.createElement('path', { d: 'M120 0C140 80 100 160 150 260', stroke: C.mist, strokeWidth: 2, fill: 'none' }),
      React.createElement('path', { d: 'M0 40L400 120', stroke: C.mist, strokeWidth: 1.5, fill: 'none' }),
    ),
    value && React.createElement(
      'div',
      {
        style: {
          position: 'absolute',
          left: `${x}%`,
          top: `${y}%`,
          width: 22,
          height: 22,
          margin: '-22px 0 0 -11px',
          backgroundColor: C.orange,
          borderRadius: '50% 50% 50% 0',
          transform: 'rotate(-45deg)',
          boxShadow: '0 0 0 4px rgba(242,140,40,.25)',
          pointerEvents: 'none',
        },
      },
      React.createElement('div', { style: { position: 'absolute', inset: 6, backgroundColor: C.ink, borderRadius: '50%' } }),
    ),
  );
}
