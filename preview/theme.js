import {
  Hct,
  SchemeTonalSpot,
  argbFromHex,
  hexFromArgb,
  sourceColorFromImageBytes,
} from 'https://cdn.jsdelivr.net/npm/@material/material-color-utilities@0.4.0/+esm';

const ROLES = [
  'primary', 'onPrimary', 'primaryContainer', 'onPrimaryContainer',
  'secondary', 'onSecondary', 'secondaryContainer', 'onSecondaryContainer',
  'tertiary', 'onTertiary', 'tertiaryContainer', 'onTertiaryContainer',
  'error', 'onError', 'errorContainer', 'onErrorContainer',
  'surface', 'surfaceDim', 'surfaceBright',
  'surfaceContainerLowest', 'surfaceContainerLow', 'surfaceContainer',
  'surfaceContainerHigh', 'surfaceContainerHighest',
  'onSurface', 'onSurfaceVariant', 'outline', 'outlineVariant',
  'inverseSurface', 'inverseOnSurface', 'inversePrimary',
];

const kebab = (s) => s.replace(/[A-Z]/g, (m) => '-' + m.toLowerCase());

// Same algorithm Android uses for wallpaper-based dynamic color (Tonal Spot, M3 Expressive 2025 spec).
export function themeVars(seedArgb, dark) {
  let scheme;
  try {
    scheme = new SchemeTonalSpot(Hct.fromInt(seedArgb), dark, 0, '2025');
  } catch {
    scheme = new SchemeTonalSpot(Hct.fromInt(seedArgb), dark, 0);
  }
  const vars = {};
  for (const role of ROLES) {
    const v = scheme[role];
    if (typeof v === 'number') vars[`--md-${kebab(role)}`] = hexFromArgb(v);
  }
  return vars;
}

export function seedFromCanvas(canvas) {
  const small = document.createElement('canvas');
  small.width = 96;
  small.height = Math.round((96 * canvas.height) / canvas.width);
  const ctx = small.getContext('2d', { willReadFrequently: true });
  ctx.drawImage(canvas, 0, 0, small.width, small.height);
  return sourceColorFromImageBytes(ctx.getImageData(0, 0, small.width, small.height).data);
}

export { argbFromHex, hexFromArgb };
