import { router } from 'expo-router';
import { useState } from 'react';

import { ApiError, messageOf } from '@/api/errors';
import { useAuth } from '@/auth/AuthProvider';
import { validateEmail } from '@/auth/validation';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';

export default function LoginScreen() {
  const { signIn } = useAuth();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [notVerified, setNotVerified] = useState(false);
  const [sending, setSending] = useState(false);

  async function submit() {
    const emailError = validateEmail(email);
    if (emailError !== undefined || password === '') {
      setError(emailError ?? 'Escribe tu contraseña.');
      return;
    }
    setError(null);
    setNotVerified(false);
    setSending(true);
    try {
      await signIn(email, password);
      // Con la sesion iniciada, las rutas protegidas llevan solas al inicio.
    } catch (cause) {
      setNotVerified(cause instanceof ApiError && cause.code === 'EMAIL_NOT_VERIFIED');
      setError(messageOf(cause));
      setSending(false);
    }
  }

  return (
    <Screen subtitle="Inicia sesión con el correo y la contraseña de tu cuenta.">
      {error !== null && <Notice kind="error" text={error} />}
      {notVerified && (
        <Button
          title="Verificar mi correo"
          variant="secondary"
          onPress={() => router.push({ pathname: '/verify-email', params: { email: email.trim() } })}
        />
      )}
      <TextField
        label="Correo"
        value={email}
        onChangeText={setEmail}
        autoCapitalize="none"
        autoComplete="email"
        keyboardType="email-address"
        textContentType="username"
        returnKeyType="next"
      />
      <TextField
        label="Contraseña"
        value={password}
        onChangeText={setPassword}
        secureTextEntry
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="current-password"
        textContentType="password"
        returnKeyType="go"
        onSubmitEditing={() => void submit()}
      />
      <Button title="Entrar" onPress={() => void submit()} loading={sending} />
      <Button title="Olvidé mi contraseña" variant="link" onPress={() => router.push('/forgot-password')} />
      <Button title="Crear una cuenta" variant="secondary" onPress={() => router.push('/register')} />
      <Button title="Tengo un código de verificación" variant="link" onPress={() => router.push('/verify-email')} />
    </Screen>
  );
}
