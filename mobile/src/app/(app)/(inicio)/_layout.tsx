import { Stack } from 'expo-router';

import { brand } from '@/config/brand';

export default function InicioLayout() {
  return (
    <Stack
      screenOptions={{
        headerTintColor: brand.colors.primary,
        headerTitleStyle: { color: brand.colors.text },
        headerBackTitle: 'Atrás',
      }}>
      <Stack.Screen name="index" options={{ title: 'Inicio', headerLargeTitle: true }} />
      <Stack.Screen name="news/[id]" options={{ title: 'Noticia' }} />
      <Stack.Screen name="news/new" options={{ title: 'Publicar noticia', presentation: 'modal' }} />
    </Stack>
  );
}
