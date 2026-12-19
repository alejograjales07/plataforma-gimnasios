import type { DocumentType } from '@/api/auth';

/**
 * Validaciones del lado de la app, iguales a las del backend, para avisar
 * antes de enviar. El backend vuelve a validar todo: es quien decide.
 */
export const MIN_PASSWORD_LENGTH = 15;
const MAX_PASSWORD_LENGTH = 128;

export type FieldErrors<K extends string> = Partial<Record<K, string>>;

export type RegisterForm = {
  firstNames: string;
  lastNames: string;
  documentType: DocumentType;
  documentNumber: string;
  birthDate: string;
  phone: string;
  alias: string;
  email: string;
  password: string;
  passwordConfirm: string;
  acceptPolicy: boolean;
};

export function validateEmail(email: string): string | undefined {
  const value = email.trim();
  if (value === '') {
    return 'Escribe tu correo.';
  }
  if (value.length > 254 || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(value)) {
    return 'El correo no tiene un formato válido.';
  }
  return undefined;
}

export function validateNewPassword(
  password: string,
  confirm: string,
): FieldErrors<'password' | 'passwordConfirm'> {
  const errors: FieldErrors<'password' | 'passwordConfirm'> = {};
  if (password.length < MIN_PASSWORD_LENGTH) {
    errors.password = `Usa al menos ${MIN_PASSWORD_LENGTH} caracteres. Una frase fácil de recordar sirve.`;
  } else if (password.length > MAX_PASSWORD_LENGTH) {
    errors.password = 'La contraseña es demasiado larga.';
  }
  if (confirm !== password) {
    errors.passwordConfirm = 'Las contraseñas no coinciden.';
  }
  return errors;
}

/** Fecha AAAA-MM-DD real y en el pasado. */
export function validateBirthDate(value: string, today: Date = new Date()): string | undefined {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value.trim());
  if (match === null) {
    return 'Escribe la fecha así: AAAA-MM-DD (por ejemplo 1995-08-23).';
  }
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(Date.UTC(year, month - 1, day));
  if (date.getUTCFullYear() !== year || date.getUTCMonth() !== month - 1 || date.getUTCDate() !== day) {
    return 'Esa fecha no existe.';
  }
  const todayUtc = Date.UTC(today.getFullYear(), today.getMonth(), today.getDate());
  if (date.getTime() >= todayUtc) {
    return 'La fecha de nacimiento debe estar en el pasado.';
  }
  return undefined;
}

export function validateRegister(form: RegisterForm, today: Date = new Date()): FieldErrors<keyof RegisterForm> {
  const errors: FieldErrors<keyof RegisterForm> = {};
  if (form.firstNames.trim() === '') {
    errors.firstNames = 'Escribe tus nombres.';
  }
  if (form.lastNames.trim() === '') {
    errors.lastNames = 'Escribe tus apellidos.';
  }
  if (!/^[A-Za-z0-9]{3,30}$/.test(form.documentNumber.trim())) {
    errors.documentNumber = 'Solo letras y números, de 3 a 30.';
  }
  const birth = validateBirthDate(form.birthDate, today);
  if (birth !== undefined) {
    errors.birthDate = birth;
  }
  const phone = form.phone.trim();
  if (phone !== '' && !/^\+[1-9][0-9]{6,14}$/.test(phone)) {
    errors.phone = 'Usa el formato internacional, por ejemplo +573001234567.';
  }
  if (!/^[A-Za-z0-9_.]{3,30}$/.test(form.alias.trim())) {
    errors.alias = 'De 3 a 30 letras, números, _ o .';
  }
  const email = validateEmail(form.email);
  if (email !== undefined) {
    errors.email = email;
  }
  Object.assign(errors, validateNewPassword(form.password, form.passwordConfirm));
  if (!form.acceptPolicy) {
    errors.acceptPolicy = 'Debes aceptar la política de tratamiento de datos.';
  }
  return errors;
}

export function hasErrors(errors: Record<string, string | undefined>): boolean {
  return Object.values(errors).some((message) => message !== undefined);
}
