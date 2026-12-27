import { describe, expect, it } from '@jest/globals';

import type { ClassSession } from '@/api/classes';

import { sessionAction } from './sessionAction';

const NOW = Date.parse('2026-12-28T12:00:00Z');

function session(overrides: Partial<ClassSession> = {}): ClassSession {
  return {
    id: 's1',
    classTypeName: 'Rumba',
    branchId: 'b1',
    branchName: 'Sede Demo Norte',
    instructorName: 'Coach Demo',
    startsAt: '2026-12-28T23:00:00Z',
    endsAt: '2026-12-29T00:00:00Z',
    date: '2026-12-28',
    startTime: '18:00',
    durationMinutes: 60,
    capacity: 20,
    availableSpots: 5,
    status: 'SCHEDULED',
    cancellationReason: null,
    reservedByMe: false,
    bookingOpensAt: '2026-12-26T23:00:00Z',
    ...overrides,
  };
}

describe('sessionAction', () => {
  it('ofrece reservar si hay cupos y la reserva ya abrió', () => {
    expect(sessionAction(session(), undefined, NOW)).toEqual({ kind: 'reserve' });
  });

  it('ofrece cancelar mi reserva', () => {
    expect(sessionAction(session({ reservedByMe: true }), 'r1', NOW)).toEqual({ kind: 'cancel', reservationId: 'r1' });
  });

  it('si aún no llega mi reserva, solo dice que está reservada', () => {
    expect(sessionAction(session({ reservedByMe: true }), undefined, NOW)).toEqual({ kind: 'reserved' });
  });

  it('clase llena', () => {
    expect(sessionAction(session({ availableSpots: 0 }), undefined, NOW)).toEqual({ kind: 'full' });
  });

  it('la reserva abre más tarde', () => {
    const opensAt = '2026-12-29T23:00:00Z';
    expect(sessionAction(session({ bookingOpensAt: opensAt }), undefined, NOW)).toEqual({ kind: 'opensLater', opensAt });
  });

  it('sin acciones si la clase fue cancelada o ya empezó', () => {
    expect(sessionAction(session({ status: 'CANCELLED' }), undefined, NOW)).toEqual({ kind: 'none' });
    expect(sessionAction(session({ startsAt: '2026-12-28T11:00:00Z' }), undefined, NOW)).toEqual({ kind: 'none' });
  });
});
