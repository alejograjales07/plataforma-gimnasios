import { Stack } from 'expo-router';

import { brand } from '@/config/brand';

/** Area con sesion. En la Tarea 12.4 se convierte en pestañas (Inicio, Clases, Comunidad, Avisos, Perfil). */
export default function AppLayout() {
  return (
    <Stack screenOptions={{ headerTintColor: brand.colors.primary, headerTitleStyle: { color: brand.colors.text } }}>
      <Stack.Screen name="index" options={{ title: 'Inicio', headerLargeTitle: true }} />
    </Stack>
  );
}
