import { Stack } from 'expo-router';

import { brand } from '@/config/brand';

export default function ClasesLayout() {
  return (
    <Stack
      screenOptions={{
        headerTintColor: brand.colors.primary,
        headerTitleStyle: { color: brand.colors.text },
        headerBackTitle: 'Atrás',
      }}>
      <Stack.Screen name="index" options={{ title: 'Clases', headerLargeTitle: true }} />
      <Stack.Screen name="reservas" options={{ title: 'Mis reservas' }} />
    </Stack>
  );
}
