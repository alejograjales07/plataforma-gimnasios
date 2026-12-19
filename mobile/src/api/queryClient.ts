import { QueryClient } from '@tanstack/react-query';

import { ApiError } from './errors';

/**
 * Reintenta solo cuando puede servir: sin conexion (status 0) o falla del
 * servidor (5xx), hasta 2 veces. Un 4xx (permiso, validacion) no se repite.
 */
export function shouldRetry(failureCount: number, error: unknown): boolean {
  if (failureCount >= 2) {
    return false;
  }
  return error instanceof ApiError && (error.status === 0 || error.status >= 500);
}

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: { retry: shouldRetry, staleTime: 30_000 },
      mutations: { retry: false },
    },
  });
}
