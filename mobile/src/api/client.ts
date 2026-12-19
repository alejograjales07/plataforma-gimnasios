import { apiConfig } from '@/config/env';

import { ApiError, NETWORK_ERROR, TIMEOUT_ERROR, toApiError } from './errors';

const TIMEOUT_MS = 10_000;

/**
 * GET a la API del backend. Devuelve el JSON ya interpretado o lanza ApiError.
 * La sesion (token) se agrega en la Tarea 12.3.
 */
export async function apiGet<T>(path: string): Promise<T> {
  if (!apiConfig.ok) {
    throw new ApiError(0, 'CONFIG_ERROR', apiConfig.problem);
  }
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  let response: Response;
  try {
    response = await fetch(apiConfig.baseUrl + path, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      signal: controller.signal,
    });
  } catch {
    if (controller.signal.aborted) {
      throw new ApiError(0, TIMEOUT_ERROR, 'El servidor tardó demasiado en responder. Inténtalo de nuevo.');
    }
    throw new ApiError(
      0,
      NETWORK_ERROR,
      'No hay conexión con el servidor. Revisa tu internet (o que el backend esté encendido) e inténtalo de nuevo.',
    );
  } finally {
    clearTimeout(timer);
  }
  const body = await readJson(response);
  if (!response.ok) {
    throw toApiError(response.status, body);
  }
  return body as T;
}

async function readJson(response: Response): Promise<unknown> {
  const text = await response.text();
  if (text === '') {
    return null;
  }
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}
