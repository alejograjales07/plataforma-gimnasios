import type { MyMembership } from '@/api/membership';
import { formatDate, plural } from '@/lib/format';

export type Tone = 'ok' | 'warning' | 'neutral';

export type MembershipSummary = { title: string; lines: string[]; tone: Tone };

/** Dias que la app destaca como "por vencer" (el backend usa 7 por defecto en sus recordatorios). */
export const EXPIRING_SOON_DAYS = 7;

/** Texto de la tarjeta de membresia del inicio, segun el estado que calcula el backend. */
export function describeMembership(m: MyMembership): MembershipSummary {
  switch (m.status) {
    case 'PENDING_VERIFICATION':
      return {
        title: 'Cuenta sin vincular',
        lines: ['Acércate a recepción con tu documento para vincular tu cuenta al gimnasio.'],
        tone: 'warning',
      };
    case 'NONE':
      return {
        title: 'Sin membresía',
        lines: ['Aún no tienes una membresía. Puedes adquirirla en recepción.'],
        tone: 'neutral',
      };
    case 'SCHEDULED':
      return {
        title: 'Membresía programada',
        lines: m.next === null ? [] : [`Tu plan ${m.next.planName} empieza el ${formatDate(m.next.startDate)}.`],
        tone: 'neutral',
      };
    case 'EXPIRED':
      return {
        title: 'Membresía vencida',
        lines: [
          m.paidThrough === null
            ? 'Tu membresía terminó.'
            : `Tu membresía cubrió hasta el ${formatDate(m.paidThrough)}.`,
          'Renuévala en recepción para seguir entrenando.',
        ],
        tone: 'warning',
      };
    case 'ACTIVE': {
      const c = m.current;
      if (c === null) {
        return { title: 'Membresía activa', lines: [], tone: 'ok' };
      }
      const lines: string[] = [];
      if (c.inGracePeriod) {
        lines.push(`Tu plan terminó el ${formatDate(c.endDate)}, pero sigues en días de gracia.`);
      } else {
        lines.push(`Vence el ${formatDate(c.endDate)} · te ${c.daysLeft === 1 ? 'queda' : 'quedan'} ${plural(c.daysLeft, 'día', 'días')}.`);
      }
      if (c.visitsRemaining !== null) {
        lines.push(`Te ${c.visitsRemaining === 1 ? 'queda' : 'quedan'} ${plural(c.visitsRemaining, 'entrada', 'entradas')}.`);
      }
      if (m.next !== null) {
        lines.push(`Ya pagaste el siguiente: ${m.next.planName}, desde el ${formatDate(m.next.startDate)}.`);
      }
      const soon = c.inGracePeriod || (m.next === null && c.daysLeft <= EXPIRING_SOON_DAYS);
      return { title: c.planName, lines, tone: soon ? 'warning' : 'ok' };
    }
  }
}
