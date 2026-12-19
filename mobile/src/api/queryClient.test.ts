import { describe, expect, it } from '@jest/globals';

import { ApiError } from './errors';
import { shouldRetry } from './queryClient';

describe('shouldRetry', () => {
  it('reintenta sin conexión o con fallas del servidor, máximo 2 veces', () => {
    expect(shouldRetry(0, new ApiError(0, 'NETWORK_ERROR', 'x'))).toBe(true);
    expect(shouldRetry(1, new ApiError(503, 'HTTP_503', 'x'))).toBe(true);
    expect(shouldRetry(2, new ApiError(503, 'HTTP_503', 'x'))).toBe(false);
  });

  it('no repite errores de permisos o validación', () => {
    expect(shouldRetry(0, new ApiError(403, 'FORBIDDEN', 'x'))).toBe(false);
    expect(shouldRetry(0, new ApiError(400, 'VALIDATION_ERROR', 'x'))).toBe(false);
    expect(shouldRetry(0, new TypeError('x'))).toBe(false);
  });
});
