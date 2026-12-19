/**
 * Marca del gimnasio (Diseno 11, seccion 8). Por ahora valores neutros de
 * desarrollo; cada gimnasio tendra su archivo de marca.
 */
export const brand = {
  appName: 'Gimnasio',
  colors: {
    primary: '#1d7a46',
    primaryText: '#ffffff',
    text: '#1b1b1b',
    muted: '#5f6368',
    border: '#d0d4d9',
    surface: 'rgba(127,127,127,0.12)',
    error: '#b3261e',
    errorSurface: '#fde7e6',
    success: '#1d7a46',
    successSurface: '#e3f4ea',
    info: '#1f4e8c',
    infoSurface: '#e6eefa',
    background: '#f6f7f9',
  },
} as const;

/** Version de la politica de tratamiento de datos que acepta quien se registra (backend: gym.identity.data-policy-version). */
export const DATA_POLICY_VERSION = '2026-10';
