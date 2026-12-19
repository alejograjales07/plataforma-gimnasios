import { router } from 'expo-router';
import { useState } from 'react';

import { forgotPassword } from '@/api/auth';
import { messageOf } from '@/api/errors';
import { validateEmail } from '@/auth/validation';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';

export default function ForgotPasswordScreen() {
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [sent, setSent] = useState(false);
  const [sending, setSending] = useState(false);

  async function submit() {
    const emailError = validateEmail(email);
    if (emailError !== undefined) {
      setError(emailError);
      return;
    }
    setError(null);
    setSending(true);
    try {
      await forgotPassword(email.trim());
      setSent(true);
    } catch (cause) {
      setError(messageOf(cause));
    } finally {
      setSending(false);
    }
  }

  if (sent) {
    return (
      <Screen title="Revisa tu correo">
        <Notice
          kind="info"
          text="Si existe una cuenta con ese correo, te enviamos un código para crear una contraseña nueva. Vence pronto: úsalo en los próximos minutos."
        />
        <Button title="Tengo el código" onPress={() => router.replace('/reset-password')} />
      </Screen>
    );
  }

  return (
    <Screen subtitle="Escribe el correo de tu cuenta y te enviaremos un código para crear una contraseña nueva.">
      {error !== null && <Notice kind="error" text={error} />}
      <TextField
        label="Correo"
        value={email}
        onChangeText={setEmail}
        autoCapitalize="none"
        autoComplete="email"
        keyboardType="email-address"
        returnKeyType="send"
        onSubmitEditing={() => void submit()}
      />
      <Button title="Enviar código" onPress={() => void submit()} loading={sending} />
      <Button title="Ya tengo un código" variant="link" onPress={() => router.push('/reset-password')} />
    </Screen>
  );
}
