import { QueryClientProvider } from '@tanstack/react-query';
import { Stack } from 'expo-router';
import { useState } from 'react';

import { createQueryClient } from '@/api/queryClient';

export default function RootLayout() {
  // Un solo cliente de datos para toda la app (se crea una vez).
  const [queryClient] = useState(createQueryClient);

  return (
    <QueryClientProvider client={queryClient}>
      <Stack>
        <Stack.Screen name="index" options={{ title: 'Sedes' }} />
      </Stack>
    </QueryClientProvider>
  );
}
