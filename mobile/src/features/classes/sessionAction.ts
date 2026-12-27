import type { ClassSession } from '@/api/classes';

/** Que puede hacer el socio con una clase del horario. */
export type SessionAction =
  | { kind: 'none' }
  | { kind: 'reserve' }
  | { kind: 'cancel'; reservationId: string }
  | { kind: 'reserved' }
  | { kind: 'opensLater'; opensAt: string }
  | { kind: 'full' };

/**
 * Decide el boton o mensaje de una clase. El backend vuelve a validar todo
 * (cupos, ventana de reserva, limite de reservas); esto solo evita ofrecer
 * acciones que de seguro fallarian.
 */
export function sessionAction(
  session: ClassSession,
  reservationId: string | undefined,
  now: number,
): SessionAction {
  if (session.status === 'CANCELLED' || new Date(session.startsAt).getTime() <= now) {
    return { kind: 'none' };
  }
  if (session.reservedByMe) {
    return reservationId !== undefined ? { kind: 'cancel', reservationId } : { kind: 'reserved' };
  }
  if (new Date(session.bookingOpensAt).getTime() > now) {
    return { kind: 'opensLater', opensAt: session.bookingOpensAt };
  }
  if (session.availableSpots <= 0) {
    return { kind: 'full' };
  }
  return { kind: 'reserve' };
}
