import { describe, expect, it } from '@jest/globals';

import { parseApiUrl } from './env';

describe('parseApiUrl', () => {
  it('acepta la IP del computador y quita la barra final', () => {
    expect(parseApiUrl('http://192.168.0.17:8081/')).toEqual({ ok: true, baseUrl: 'http://192.168.0.17:8081' });
    expect(parseApiUrl('  https://api.ejemplo.com  ')).toEqual({ ok: true, baseUrl: 'https://api.ejemplo.com' });
  });

  it('explica qué hacer si falta la variable', () => {
    const result = parseApiUrl(undefined);
    expect(result.ok).toBe(false);
    if (!result.ok) {
      expect(result.problem).toContain('.env.local');
    }
  });

  it('rechaza direcciones que no son http ni https', () => {
    expect(parseApiUrl('192.168.0.17:8081').ok).toBe(false);
    expect(parseApiUrl('ftp://servidor').ok).toBe(false);
  });
});
