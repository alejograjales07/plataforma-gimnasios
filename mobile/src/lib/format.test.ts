import { describe, expect, it } from '@jest/globals';

import { dayChip, formatDate, nextDays, plural, toIsoDate } from './format';

describe('fechas', () => {
  it('las fechas sin hora no cambian de día por la zona horaria', () => {
    expect(formatDate('2026-12-31')).toBe('31 de diciembre de 2026');
  });

  it('calcula los próximos días cruzando de mes y de año', () => {
    expect(nextDays(3, new Date(2026, 11, 30))).toEqual(['2026-12-30', '2026-12-31', '2027-01-01']);
    expect(toIsoDate(new Date(2027, 0, 5))).toBe('2027-01-05');
  });

  it('arma el texto de los botones de día', () => {
    const chip = dayChip('2026-12-28');
    expect(chip.day).toBe(28);
    expect(chip.weekday.toLowerCase()).toContain('lun');
  });

  it('singular y plural', () => {
    expect(plural(1, 'cupo', 'cupos')).toBe('1 cupo');
    expect(plural(3, 'cupo', 'cupos')).toBe('3 cupos');
  });
});
