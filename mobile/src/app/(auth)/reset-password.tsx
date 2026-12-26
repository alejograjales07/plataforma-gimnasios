import { router } from 'expo-router';
import { useState } from 'react';

import { resetPassword } from '@/api/auth';
import { ApiError, messageOf } from '@/api/errors';
import { type FieldErrors, hasErrors, MIN_PASSWORD_LENGTH, validateNewPassword } from '@/auth/validation';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';

export default function ResetPasswordScreen() {
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [errors, setErrors] = useState<FieldErrors<'code' | 'password' | 'passwordConfirm'>>({});
  const [serverError, setServerError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const [sending, setSending] = useState(false);

  async function submit() {
    const found: FieldErrors<'code' | 'password' | 'passwordConfirm'> = {
      ...validateNewPassword(password, confirm),
      code: code.trim() === '' ? 'Pega el código que te llegó al correo.' : undefined,
    };
    setErrors(found);
    setServerError(null);
    if (hasErrors(found)) {
      return;
    }
    setSending(true);
    try {
      await resetPassword(code.trim(), password);
      setDone(true);
    } catch (cause) {
      if (cause instanceof ApiError && cause.fieldErrors.newPassword !== undefined) {
        setErrors((current) => ({ ...current, password: cause.fieldErrors.newPassword }));
      }
      setServerError(messageOf(cause));
    } finally {
      setSending(false);
    }
  }

  if (done) {
    return (
      <Screen title="Contraseña actualizada">
        <Notice
          kind="success"
          text="Ya puedes iniciar sesión con tu contraseña nueva. Por seguridad, se cerraron tus sesiones en otros dispositivos."
        />
        <Button title="Iniciar sesión" onPress={() => router.replace('/login')} />
      </Screen>
    );
  }

  return (
    <Screen subtitle="Pega el código del correo «Restablece tu contraseña» y escribe la nueva.">
      {serverError !== null && <Notice kind="error" text={serverError} />}
      <TextField
        label="Código"
        value={code}
        onChangeText={setCode}
        error={errors.code}
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="one-time-code"
        textContentType="oneTimeCode"
      />
      <TextField
        label="Contraseña nueva"
        value={password}
        onChangeText={setPassword}
        error={errors.password}
        secureTextEntry
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="new-password"
        textContentType="newPassword"
        hint={`Al menos ${MIN_PASSWORD_LENGTH} caracteres, sin tu correo ni tu alias.`}
      />
      <TextField
        label="Repite la contraseña nueva"
        value={confirm}
        onChangeText={setConfirm}
        error={errors.passwordConfirm}
        secureTextEntry
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="new-password"
        textContentType="newPassword"
      />
      <Button title="Guardar contraseña" onPress={() => void submit()} loading={sending} />
    </Screen>
  );
}
