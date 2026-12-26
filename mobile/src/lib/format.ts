/**
 * Fechas en espanol de Colombia. Las fechas sin hora (AAAA-MM-DD) se leen
 * como fecha local, para que no cambien de dia por la zona horaria.
 */
const DATE = new Intl.DateTimeFormat('es-CO', { day: 'numeric', month: 'long', year: 'numeric' });
const DATE_TIME = new Intl.DateTimeFormat('es-CO', {
  day: 'numeric',
  month: 'short',
  hour: 'numeric',
  minute: '2-digit',
});

export function parseLocalDate(value: string): Date {
  const [year, month, day] = value.split('-').map(Number);
  return new Date(year, month - 1, day);
}

/** "2026-12-30" -> "30 de diciembre de 2026" */
export function formatDate(value: string): string {
  return DATE.format(parseLocalDate(value));
}

/** Instante ISO -> "19 dic, 3:40 p. m." */
export function formatDateTime(value: string): string {
  return DATE_TIME.format(new Date(value));
}

/** plural(1, 'día', 'días') -> "1 día" */
export function plural(count: number, one: string, many: string): string {
  return `${count} ${count === 1 ? one : many}`;
}
