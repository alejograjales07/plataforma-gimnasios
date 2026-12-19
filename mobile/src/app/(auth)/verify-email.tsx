import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';

import { resendVerification, verifyEmail } from '@/api/auth';
import { messageOf } from '@/api/errors';
import { validateEmail } from '@/auth/validation';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';

export default function VerifyEmailScreen() {
  const params = useLocalSearchParams<{ email?: string; justRegistered?: string }>();
  const [email, setEmail] = useState(params.email ?? '');
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(
    params.justRegistered === '1'
      ? 'Si los datos son correctos, te enviamos un correo para activar tu cuenta. Copia el código del correo y pégalo aquí.'
      : null,
  );
  const [verified, setVerified] = useState(false);
  const [sending, setSending] = useState(false);
  const [resending, setResending] = useState(false);

  async function submit() {
    const value = code.trim();
    if (value === '') {
      setError('Pega el código que te llegó al correo.');
      return;
    }
    setError(null);
    setSending(true);
    try {
      await verifyEmail(value);
      setVerified(true);
      setInfo(null);
    } catch (cause) {
      setError(messageOf(cause));
    } finally {
      setSending(false);
    }
  }

  async function resend() {
    const emailError = validateEmail(email);
    if (emailError !== undefined) {
      setError(emailError);
      return;
    }
    setError(null);
    setResending(true);
    try {
      await resendVerification(email.trim());
      setInfo('Si la cuenta existe y no está activada, te enviamos un correo nuevo. El código anterior deja de servir.');
    } catch (cause) {
      setError(messageOf(cause));
    } finally {
      setResending(false);
    }
  }

  if (verified) {
    return (
      <Screen title="¡Cuenta activada!">
        <Notice kind="success" text="Tu correo quedó verificado. Ya puedes iniciar sesión." />
        <Button title="Iniciar sesión" onPress={() => router.replace('/login')} />
      </Screen>
    );
  }

  return (
    <Screen subtitle="Abre el correo «Activa tu cuenta», copia el código y pégalo aquí.">
      {info !== null && <Notice kind="info" text={info} />}
      {error !== null && <Notice kind="error" text={error} />}
      <TextField
        label="Código"
        value={code}
        onChangeText={setCode}
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="one-time-code"
        textContentType="oneTimeCode"
        returnKeyType="go"
        onSubmitEditing={() => void submit()}
      />
      <Button title="Verificar" onPress={() => void submit()} loading={sending} />

      <TextField
        label="¿No te llegó? Tu correo"
        value={email}
        onChangeText={setEmail}
        autoCapitalize="none"
        autoComplete="email"
        keyboardType="email-address"
      />
      <Button title="Enviar un correo nuevo" variant="secondary" onPress={() => void resend()} loading={resending} />
    </Screen>
  );
}
