import { Stack } from 'expo-router';

import { brand } from '@/config/brand';

export const unstable_settings = { initialRouteName: 'login' };

export default function AuthLayout() {
  return (
    <Stack
      screenOptions={{
        headerTintColor: brand.colors.primary,
        headerTitleStyle: { color: brand.colors.text },
        headerBackTitle: 'Atrás',
      }}>
      <Stack.Screen name="login" options={{ title: brand.appName, headerLargeTitle: true }} />
      <Stack.Screen name="register" options={{ title: 'Crear cuenta' }} />
      <Stack.Screen name="verify-email" options={{ title: 'Verificar correo' }} />
      <Stack.Screen name="forgot-password" options={{ title: 'Olvidé mi contraseña' }} />
      <Stack.Screen name="reset-password" options={{ title: 'Nueva contraseña' }} />
    </Stack>
  );
}
