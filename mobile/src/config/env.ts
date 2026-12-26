import Constants from 'expo-constants';

/**
 * Configuracion que llega por variables de entorno de Expo (Diseno 11, seccion 6).
 *
 * EXPO_PUBLIC_API_URL se escribe en mobile/.env.local (no se sube a GitHub):
 * - "auto" (desarrollo): el backend esta en el mismo computador que sirve la
 *   app con Expo, en el puerto 8081. Asi no hay que cambiar nada cuando el
 *   router le asigna otra IP al computador.
 * - Una direccion completa (por ejemplo https://api.ejemplo.com) en cualquier
 *   otro caso. Las versiones para las tiendas siempre usan una direccion fija.
 *
 * Todo lo que empieza por EXPO_PUBLIC_ queda dentro de la app: nunca se
 * guardan secretos aqui. Expo solo reemplaza la forma exacta
 * `process.env.EXPO_PUBLIC_API_URL`.
 */
export type ApiConfig = { ok: true; baseUrl: string } | { ok: false; problem: string };

export const BACKEND_DEV_PORT = 8081;

/**
 * Valida y normaliza la direccion del backend (sin "/" final).
 * hostUri: direccion del servidor de Expo, por ejemplo "192.168.0.14:8082".
 */
export function parseApiUrl(raw: string | undefined, hostUri?: string | null): ApiConfig {
  const value = (raw ?? '').trim();
  if (value === '') {
    return {
      ok: false,
      problem:
        'Falta EXPO_PUBLIC_API_URL. Crea mobile/.env.local a partir de mobile/.env.example y reinicia Expo.',
    };
  }
  if (value.toLowerCase() === 'auto') {
    const host = (hostUri ?? '').split(':')[0]?.trim() ?? '';
    if (host === '') {
      return {
        ok: false,
        problem: 'EXPO_PUBLIC_API_URL=auto solo funciona en desarrollo con Expo. Escribe la dirección completa del servidor.',
      };
    }
    return { ok: true, baseUrl: `http://${host}:${BACKEND_DEV_PORT}` };
  }
  if (!/^https?:\/\/[^\s/]+(:\d+)?(\/.*)?$/.test(value)) {
    return {
      ok: false,
      problem: `EXPO_PUBLIC_API_URL no es una dirección válida: "${value}". Ejemplo: http://192.168.0.17:8081`,
    };
  }
  return { ok: true, baseUrl: value.replace(/\/+$/, '') };
}

export const apiConfig: ApiConfig = parseApiUrl(process.env.EXPO_PUBLIC_API_URL, Constants.expoConfig?.hostUri);
