import { describe, expect, it } from '@jest/globals';

import { hasErrors, type RegisterForm, validateBirthDate, validateEmail, validateNewPassword, validateRegister } from './validation';

const TODAY = new Date(2026, 11, 19);

const valid: RegisterForm = {
  firstNames: 'Persona',
  lastNames: 'Ficticia',
  documentType: 'CC',
  documentNumber: '1234567',
  birthDate: '1995-08-23',
  phone: '',
  alias: 'persona_demo',
  email: 'persona@ejemplo.com',
  password: 'una frase larga y facil de recordar',
  passwordConfirm: 'una frase larga y facil de recordar',
  acceptPolicy: true,
};

describe('validaciones del registro', () => {
  it('un formulario correcto no tiene errores', () => {
    expect(hasErrors(validateRegister(valid, TODAY))).toBe(false);
  });

  it('marca cada campo con su problema', () => {
    const errors = validateRegister(
      { ...valid, alias: 'a!', phone: '3001234567', password: 'corta', acceptPolicy: false },
      TODAY,
    );
    expect(errors.alias).toBeDefined();
    expect(errors.phone).toContain('+57');
    expect(errors.password).toContain('15');
    expect(errors.passwordConfirm).toBeDefined();
    expect(errors.acceptPolicy).toBeDefined();
  });

  it('valida fechas reales y en el pasado', () => {
    expect(validateBirthDate('1995-08-23', TODAY)).toBeUndefined();
    expect(validateBirthDate('23/08/1995', TODAY)).toContain('AAAA-MM-DD');
    expect(validateBirthDate('2001-02-30', TODAY)).toBe('Esa fecha no existe.');
    expect(validateBirthDate('2026-12-19', TODAY)).toContain('pasado');
  });

  it('valida el correo y que las contraseñas coincidan', () => {
    expect(validateEmail('sin-arroba')).toBeDefined();
    expect(validateEmail(' persona@ejemplo.com ')).toBeUndefined();
    expect(validateNewPassword('una frase larga y facil', 'otra cosa').passwordConfirm).toBeDefined();
  });
});
