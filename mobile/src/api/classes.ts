import { apiGet, apiPost } from './client';

/** Una clase grupal en el horario (GET /api/v1/classes). date y startTime: hora local del gimnasio. */
export type ClassSession = {
  id: string;
  classTypeName: string;
  branchId: string;
  branchName: string;
  instructorName: string | null;
  startsAt: string;
  endsAt: string;
  date: string;
  startTime: string;
  durationMinutes: number;
  capacity: number;
  availableSpots: number;
  status: 'SCHEDULED' | 'CANCELLED' | string;
  cancellationReason: string | null;
  reservedByMe: boolean;
  bookingOpensAt: string;
};

/** Una reserva mia (GET /api/v1/me/class-reservations: solo las proximas). */
export type ClassReservation = {
  id: string;
  sessionId: string;
  classTypeName: string;
  branchId: string;
  branchName: string;
  startsAt: string;
  endsAt: string;
  date: string;
  startTime: string;
  status: string;
  cancellationReason: string | null;
  sessionStatus: string;
  sessionCancellationReason: string | null;
  cancellableUntil: string;
  reservedAt: string;
};

/** 7 dias de clases de una sede, desde hoy. */
export function listClassWeek(branchId: string): Promise<ClassSession[]> {
  return apiGet<ClassSession[]>(`/api/v1/classes?branchId=${encodeURIComponent(branchId)}`);
}

export function reserveSession(sessionId: string): Promise<ClassReservation> {
  return apiPost<ClassReservation>(`/api/v1/classes/sessions/${encodeURIComponent(sessionId)}/reservations`);
}

export function listMyReservations(): Promise<ClassReservation[]> {
  return apiGet<ClassReservation[]>('/api/v1/me/class-reservations');
}

export function cancelReservation(reservationId: string): Promise<ClassReservation> {
  return apiPost<ClassReservation>(`/api/v1/me/class-reservations/${encodeURIComponent(reservationId)}/cancel`);
}
