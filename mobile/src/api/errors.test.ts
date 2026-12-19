import { describe, expect, it } from '@jest/globals';

import { ApiError, messageOf, toApiError } from './errors';

describe('toApiError', () => {
  it('usa el code y el detail de Problem Details', () => {
    const error = toApiError(409, { code: 'ORDER_PENDING', title: 'Pago en curso', detail: 'Termina tu pago.' });
    expect(error).toBeInstanceOf(ApiError);
    expect(error.status).toBe(409);
    expect(error.code).toBe('ORDER_PENDING');
    expect(error.detail).toBe('Termina tu pago.');
  });

  it('se defiende de cuerpos que no son Problem Details', () => {
    const error = toApiError(502, null);
    expect(error.code).toBe('HTTP_502');
    expect(error.detail).toContain('error inesperado');
  });

  it('usa el título si no hay detalle', () => {
    expect(toApiError(403, { title: 'Sin permiso' }).detail).toBe('Sin permiso');
  });
});

describe('messageOf', () => {
  it('nunca muestra errores técnicos a la persona', () => {
    expect(messageOf(new TypeError('Network request failed'))).toContain('error inesperado');
    expect(messageOf(new ApiError(400, 'X', 'Mensaje claro'))).toBe('Mensaje claro');
  });
});
