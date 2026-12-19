import { beforeEach, describe, expect, it, jest } from '@jest/globals';

import type { RawResponse } from '../api/http';
import { currentAccessToken, endSession, expireSession, onSessionExpired, refreshSession, startSession } from './session';

// Keychain y red de mentira: las pruebas no tocan el dispositivo ni el backend.
let mockStored: string | null = null;
jest.mock('./tokenStore', () => ({
  readRefreshToken: jest.fn(async () => mockStored),
  saveRefreshToken: jest.fn(async (token: string) => {
    mockStored = token;
  }),
  clearRefreshToken: jest.fn(async () => {
    mockStored = null;
  }),
}));
const mockSend = jest.fn<(method: string, path: string, options?: unknown) => Promise<RawResponse>>();
jest.mock('../api/http', () => ({ send: (...args: [string, string, unknown]) => mockSend(...args) }));

const tokens = (n: number) => ({
  tokenType: 'Bearer',
  accessToken: `acceso-${n}`,
  expiresIn: 900,
  refreshToken: `renovacion-${n}`,
  refreshTokenExpiresAt: '2027-01-01T00:00:00Z',
});

beforeEach(async () => {
  mockSend.mockReset();
  await endSession();
});

describe('sesión', () => {
  it('guarda la renovación en el Keychain y el acceso solo en memoria', async () => {
    await startSession(tokens(1), 0);
    expect(mockStored).toBe('renovacion-1');
    expect(currentAccessToken(0)).toBe('acceso-1');
    // 30 segundos antes de vencer ya no se usa.
    expect(currentAccessToken(900_000 - 29_000)).toBeNull();
  });

  it('dos renovaciones al mismo tiempo hacen una sola petición', async () => {
    mockStored = 'renovacion-1';
    mockSend.mockResolvedValue({ status: 200, body: tokens(2) });

    const [a, b] = await Promise.all([refreshSession(), refreshSession()]);

    expect(a).toBe('ok');
    expect(b).toBe('ok');
    expect(mockSend).toHaveBeenCalledTimes(1);
    expect(mockStored).toBe('renovacion-2');
  });

  it('si el backend rechaza la renovación, borra la sesión', async () => {
    mockStored = 'renovacion-vieja';
    mockSend.mockResolvedValue({ status: 401, body: { code: 'INVALID_REFRESH_TOKEN' } });

    expect(await refreshSession()).toBe('invalid');
    expect(mockStored).toBeNull();
  });

  it('sin conexión no borra la sesión guardada', async () => {
    mockStored = 'renovacion-1';
    mockSend.mockRejectedValue(new Error('sin red'));

    expect(await refreshSession()).toBe('unavailable');
    expect(mockStored).toBe('renovacion-1');
  });

  it('sin token guardado no llama al servidor', async () => {
    expect(await refreshSession()).toBe('invalid');
    expect(mockSend).not.toHaveBeenCalled();
  });

  it('avisa cuando la sesión vence', async () => {
    const listener = jest.fn();
    const unsubscribe = onSessionExpired(listener);
    await expireSession();
    unsubscribe();
    await expireSession();
    expect(listener).toHaveBeenCalledTimes(1);
  });
});
