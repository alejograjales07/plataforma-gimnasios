import { apiConfig } from '@/config/env';

import { ApiError, NETWORK_ERROR, TIMEOUT_ERROR } from './errors';

const TIMEOUT_MS = 10_000;

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'DELETE';

export type RawResponse = { status: number; body: unknown };

/**
 * Envia una peticion al backend y devuelve estado y cuerpo, sin interpretar
 * errores HTTP. Solo lanza ApiError si no hubo respuesta (sin red, tiempo
 * agotado o configuracion invalida). Nunca escribe el token en registros.
 */
export async function send(
  method: HttpMethod,
  path: string,
  options: { body?: unknown; token?: string } = {},
): Promise<RawResponse> {
  if (!apiConfig.ok) {
    throw new ApiError(0, 'CONFIG_ERROR', apiConfig.problem);
  }
  const headers: Record<string, string> = { Accept: 'application/json' };
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  if (options.token !== undefined) {
    headers.Authorization = `Bearer ${options.token}`;
  }
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  let response: Response;
  try {
    response = await fetch(apiConfig.baseUrl + path, {
      method,
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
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
  return { status: response.status, body: await readJson(response) };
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
