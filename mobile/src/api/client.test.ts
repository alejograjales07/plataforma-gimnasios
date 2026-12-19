import { beforeEach, describe, expect, it, jest } from '@jest/globals';

import { apiGet } from './client';
import { ApiError } from './errors';
import type { RawResponse } from './http';

const mockSend = jest.fn<(method: string, path: string, options?: { token?: string }) => Promise<RawResponse>>();
jest.mock('./http', () => ({ send: (...args: [string, string, { token?: string }]) => mockSend(...args) }));

const mockSession = {
  currentAccessToken: jest.fn<() => string | null>(),
  refreshSession: jest.fn<() => Promise<'ok' | 'invalid' | 'unavailable'>>(),
  expireSession: jest.fn(async () => undefined),
};
jest.mock('../auth/session', () => ({
  currentAccessToken: () => mockSession.currentAccessToken(),
  refreshSession: () => mockSession.refreshSession(),
  expireSession: () => mockSession.expireSession(),
}));

beforeEach(() => {
  mockSend.mockReset();
  mockSession.currentAccessToken.mockReset();
  mockSession.refreshSession.mockReset();
  mockSession.expireSession.mockClear();
});

describe('apiGet con sesión', () => {
  it('envía el token de acceso', async () => {
    mockSession.currentAccessToken.mockReturnValue('acceso-1');
    mockSend.mockResolvedValue({ status: 200, body: { ok: true } });

    expect(await apiGet('/api/v1/me')).toEqual({ ok: true });
    expect(mockSend.mock.calls[0][2]?.token).toBe('acceso-1');
  });

  it('ante un 401 renueva una vez y repite', async () => {
    mockSession.currentAccessToken.mockReturnValueOnce('acceso-viejo').mockReturnValue('acceso-nuevo');
    mockSession.refreshSession.mockResolvedValue('ok');
    mockSend.mockResolvedValueOnce({ status: 401, body: null }).mockResolvedValueOnce({ status: 200, body: 'listo' });

    expect(await apiGet('/api/v1/me')).toBe('listo');
    expect(mockSession.refreshSession).toHaveBeenCalledTimes(1);
    expect(mockSend.mock.calls[1][2]?.token).toBe('acceso-nuevo');
  });

  it('si la renovación no sirve, cierra la sesión y avisa', async () => {
    mockSession.currentAccessToken.mockReturnValue(null);
    mockSession.refreshSession.mockResolvedValue('invalid');

    await expect(apiGet('/api/v1/me')).rejects.toMatchObject({ code: 'SESSION_EXPIRED', status: 401 });
    expect(mockSession.expireSession).toHaveBeenCalledTimes(1);
    expect(mockSend).not.toHaveBeenCalled();
  });

  it('sin conexión no cierra la sesión', async () => {
    mockSession.currentAccessToken.mockReturnValue(null);
    mockSession.refreshSession.mockResolvedValue('unavailable');

    await expect(apiGet('/api/v1/me')).rejects.toBeInstanceOf(ApiError);
    expect(mockSession.expireSession).not.toHaveBeenCalled();
  });

  it('los endpoints públicos no usan token', async () => {
    mockSend.mockResolvedValue({ status: 200, body: [] });

    await apiGet('/api/v1/branches', { auth: false });

    expect(mockSend.mock.calls[0][2]?.token).toBeUndefined();
    expect(mockSession.currentAccessToken).not.toHaveBeenCalled();
  });

  it('devuelve el error del backend con sus campos', async () => {
    mockSession.currentAccessToken.mockReturnValue('acceso-1');
    mockSend.mockResolvedValue({
      status: 400,
      body: { code: 'VALIDATION_FAILED', detail: 'Uno o más campos no son válidos.', errors: [{ field: 'alias', message: 'Muy corto' }] },
    });

    await expect(apiGet('/x')).rejects.toMatchObject({ code: 'VALIDATION_FAILED', fieldErrors: { alias: 'Muy corto' } });
  });
});
