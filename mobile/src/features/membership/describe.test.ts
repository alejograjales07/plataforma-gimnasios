import { describe, expect, it } from '@jest/globals';

import type { MyMembership } from '../../api/membership';
import { describeMembership } from './describe';

const base: MyMembership = { status: 'NONE', today: '2026-12-19', current: null, next: null, paidThrough: null };

const current = {
  planName: 'Mensual',
  startDate: '2026-12-01',
  endDate: '2026-12-31',
  daysLeft: 13,
  inGracePeriod: false,
  visitsIncluded: null,
  visitsRemaining: null,
  branchAccess: 'ALL_BRANCHES',
  branchIds: [],
  includesGroupClasses: true,
};

describe('describeMembership', () => {
  it('cuenta sin vincular: explica que debe ir a recepción', () => {
    const s = describeMembership({ ...base, status: 'PENDING_VERIFICATION' });
    expect(s.tone).toBe('warning');
    expect(s.lines[0]).toContain('recepción');
  });

  it('activa: muestra el vencimiento y los días restantes', () => {
    const s = describeMembership({ ...base, status: 'ACTIVE', current });
    expect(s.title).toBe('Mensual');
    expect(s.tone).toBe('ok');
    expect(s.lines[0]).toContain('31 de diciembre');
    expect(s.lines[0]).toContain('13 días');
  });

  it('por vencer (7 días o menos y sin la siguiente pagada): advierte', () => {
    expect(describeMembership({ ...base, status: 'ACTIVE', current: { ...current, daysLeft: 1 } }).tone).toBe('warning');
    const paidNext = describeMembership({
      ...base,
      status: 'ACTIVE',
      current: { ...current, daysLeft: 1 },
      next: { planName: 'Mensual', startDate: '2027-01-01', endDate: '2027-01-31' },
    });
    expect(paidNext.tone).toBe('ok');
    expect(paidNext.lines.join(' ')).toContain('Ya pagaste');
  });

  it('vencida: indica hasta cuándo cubrió', () => {
    const s = describeMembership({ ...base, status: 'EXPIRED', paidThrough: '2026-11-30' });
    expect(s.lines[0]).toContain('30 de noviembre');
  });
});
