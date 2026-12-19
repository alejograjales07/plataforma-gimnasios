import { send } from '@/api/http';

import { clearRefreshToken, readRefreshToken, saveRefreshToken } from './tokenStore';

/** Respuesta de /auth/login y /auth/refresh. */
export type TokenResponse = {
  tokenType: string;
  accessToken: string;
  expiresIn: number;
  refreshToken: string;
  refreshTokenExpiresAt: string;
};

/** ok = sesion renovada; invalid = hay que iniciar sesion; unavailable = no se pudo preguntar (sin red, 5xx, 429). */
export type RefreshResult = 'ok' | 'invalid' | 'unavailable';

/** Se renueva un poco antes de que venza, para no enviar un token a punto de expirar. */
const EARLY_RENEW_MS = 30_000;

/** El token de acceso vive solo en memoria (Diseno 11, seccion 7). */
let access: { token: string; expiresAt: number } | null = null;

/**
 * Una sola renovacion a la vez: si dos pantallas piden renovar juntas, ambas
 * esperan la misma. El backend cierra toda la sesion si un token de
 * renovacion se usa dos veces.
 */
let inFlight: Promise<RefreshResult> | null = null;

const expiredListeners = new Set<() => void>();

export async function startSession(tokens: TokenResponse, now: number = Date.now()): Promise<void> {
  await saveRefreshToken(tokens.refreshToken);
  access = { token: tokens.accessToken, expiresAt: now + tokens.expiresIn * 1000 };
}

/** Token de acceso vigente, o null si no hay o esta por vencer. */
export function currentAccessToken(now: number = Date.now()): string | null {
  if (access === null || access.expiresAt - EARLY_RENEW_MS <= now) {
    return null;
  }
  return access.token;
}

export function refreshSession(): Promise<RefreshResult> {
  if (inFlight === null) {
    inFlight = renew().finally(() => {
      inFlight = null;
    });
  }
  return inFlight;
}

async function renew(): Promise<RefreshResult> {
  const refreshToken = await readRefreshToken();
  if (refreshToken === null) {
    access = null;
    return 'invalid';
  }
  let response;
  try {
    response = await send('POST', '/api/v1/auth/refresh', { body: { refreshToken } });
  } catch {
    return 'unavailable';
  }
  if (response.status === 200) {
    await startSession(response.body as TokenResponse);
    return 'ok';
  }
  if (response.status === 400 || response.status === 401) {
    await endSession();
    return 'invalid';
  }
  return 'unavailable';
}

/** Borra la sesion de este dispositivo (memoria y Keychain). */
export async function endSession(): Promise<void> {
  access = null;
  await clearRefreshToken();
}

/** La sesion ya no sirve: se borra y se avisa a la app para que vuelva a "iniciar sesion". */
export async function expireSession(): Promise<void> {
  await endSession();
  expiredListeners.forEach((listener) => listener());
}

export function onSessionExpired(listener: () => void): () => void {
  expiredListeners.add(listener);
  return () => {
    expiredListeners.delete(listener);
  };
}
