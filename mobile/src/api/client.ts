import { currentAccessToken, expireSession, refreshSession } from '@/auth/session';

import { ApiError, NETWORK_ERROR, toApiError } from './errors';
import { type HttpMethod, type RawResponse, send } from './http';

type RequestOptions = {
  body?: unknown;
  /** true (por defecto) = con sesion: agrega el token y lo renueva si hace falta. */
  auth?: boolean;
};

/**
 * Peticion a la API. Con sesion:
 * - usa el token de acceso; si no hay o esta por vencer, renueva primero;
 * - si el backend responde 401, renueva UNA vez y repite;
 * - si la sesion ya no sirve, la cierra y lanza SESSION_EXPIRED.
 */
export async function apiRequest<T>(method: HttpMethod, path: string, options: RequestOptions = {}): Promise<T> {
  const { body, auth = true } = options;
  if (!auth) {
    return parse<T>(await send(method, path, { body }));
  }
  let token = currentAccessToken() ?? (await renewOrFail());
  let response = await send(method, path, { body, token });
  if (response.status === 401) {
    token = await renewOrFail();
    response = await send(method, path, { body, token });
    if (response.status === 401) {
      await expireSession();
      throw sessionExpired();
    }
  }
  return parse<T>(response);
}

export function apiGet<T>(path: string, options: Omit<RequestOptions, 'body'> = {}): Promise<T> {
  return apiRequest<T>('GET', path, options);
}

export function apiPost<T>(path: string, body?: unknown, options: Omit<RequestOptions, 'body'> = {}): Promise<T> {
  return apiRequest<T>('POST', path, { ...options, body });
}

export function apiPut<T>(path: string, body?: unknown, options: Omit<RequestOptions, 'body'> = {}): Promise<T> {
  return apiRequest<T>('PUT', path, { ...options, body });
}

export function apiDelete<T>(path: string, options: Omit<RequestOptions, 'body'> = {}): Promise<T> {
  return apiRequest<T>('DELETE', path, options);
}

async function renewOrFail(): Promise<string> {
  const result = await refreshSession();
  const token = result === 'ok' ? currentAccessToken() : null;
  if (token !== null) {
    return token;
  }
  if (result === 'unavailable') {
    throw new ApiError(
      0,
      NETWORK_ERROR,
      'No hay conexión con el servidor. Revisa tu internet (o que el backend esté encendido) e inténtalo de nuevo.',
    );
  }
  await expireSession();
  throw sessionExpired();
}

function sessionExpired(): ApiError {
  return new ApiError(401, 'SESSION_EXPIRED', 'Tu sesión terminó. Inicia sesión de nuevo.');
}

function parse<T>(response: RawResponse): T {
  if (response.status >= 200 && response.status < 300) {
    return response.body as T;
  }
  throw toApiError(response.status, response.body);
}
