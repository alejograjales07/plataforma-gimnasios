/**
 * Configuracion que llega por variables de entorno de Expo (Diseno 11, seccion 6).
 *
 * EXPO_PUBLIC_API_URL se escribe en mobile/.env.local (no se sube a GitHub).
 * Todo lo que empieza por EXPO_PUBLIC_ queda dentro de la app: nunca se
 * guardan secretos aqui.
 *
 * Expo solo reemplaza la forma exacta `process.env.EXPO_PUBLIC_API_URL`.
 */
export type ApiConfig = { ok: true; baseUrl: string } | { ok: false; problem: string };

/** Valida y normaliza la direccion del backend (sin "/" final). */
export function parseApiUrl(raw: string | undefined): ApiConfig {
  const value = (raw ?? '').trim();
  if (value === '') {
    return {
      ok: false,
      problem:
        'Falta EXPO_PUBLIC_API_URL. Crea mobile/.env.local a partir de mobile/.env.example y reinicia Expo.',
    };
  }
  if (!/^https?:\/\/[^\s/]+(:\d+)?(\/.*)?$/.test(value)) {
    return {
      ok: false,
      problem: `EXPO_PUBLIC_API_URL no es una dirección válida: "${value}". Ejemplo: http://192.168.0.17:8081`,
    };
  }
  return { ok: true, baseUrl: value.replace(/\/+$/, '') };
}

export const apiConfig: ApiConfig = parseApiUrl(process.env.EXPO_PUBLIC_API_URL);
