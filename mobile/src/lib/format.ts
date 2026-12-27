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

const WEEKDAY = new Intl.DateTimeFormat('es-CO', { weekday: 'short' });
const LONG_DAY = new Intl.DateTimeFormat('es-CO', { weekday: 'long', day: 'numeric', month: 'long' });

/** Fecha local -> "AAAA-MM-DD". */
export function toIsoDate(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${month}-${day}`;
}

/** Los proximos n dias desde "from" (incluido), como "AAAA-MM-DD". */
export function nextDays(n: number, from: Date = new Date()): string[] {
  return Array.from({ length: n }, (_, i) =>
    toIsoDate(new Date(from.getFullYear(), from.getMonth(), from.getDate() + i)),
  );
}

/** "2026-12-28" -> { weekday: "lun", day: 28 } (para los botones de dia). */
export function dayChip(value: string): { weekday: string; day: number } {
  const date = parseLocalDate(value);
  return { weekday: WEEKDAY.format(date).replace('.', ''), day: date.getDate() };
}

/** "2026-12-28" -> "lunes, 28 de diciembre" */
export function formatLongDay(value: string): string {
  return LONG_DAY.format(parseLocalDate(value));
}
