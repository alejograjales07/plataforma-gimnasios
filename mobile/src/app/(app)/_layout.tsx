import { Ionicons } from '@expo/vector-icons';
import { useQuery } from '@tanstack/react-query';
import { Tabs } from 'expo-router';
import type { ComponentProps } from 'react';
import type { ColorValue } from 'react-native';

import { getUnreadCount } from '@/api/notifications';
import { queryKeys } from '@/api/queryKeys';
import { brand } from '@/config/brand';

type IconName = ComponentProps<typeof Ionicons>['name'];

/** Icono de una pestaña (la barra le pasa el color segun si esta activa). */
function icon(name: IconName) {
  function TabIcon({ color, size }: { color: ColorValue; size: number }) {
    return <Ionicons name={name} color={typeof color === 'string' ? color : undefined} size={size} />;
  }
  return TabIcon;
}

/** Area con sesion: pestañas Inicio, Clases, Comunidad, Avisos y Perfil (Diseno 11, seccion 5). */
export default function AppLayout() {
  const unread = useQuery({ queryKey: queryKeys.unreadCount, queryFn: getUnreadCount, refetchInterval: 60_000 });
  const badge = unread.data !== undefined && unread.data > 0 ? (unread.data > 99 ? '99+' : unread.data) : undefined;

  return (
    <Tabs
      screenOptions={{
        tabBarActiveTintColor: brand.colors.primary,
        headerTintColor: brand.colors.primary,
        headerTitleStyle: { color: brand.colors.text },
      }}>
      <Tabs.Screen name="(inicio)" options={{ title: 'Inicio', headerShown: false, tabBarIcon: icon('home-outline') }} />
      <Tabs.Screen name="clases" options={{ title: 'Clases', headerShown: false, tabBarIcon: icon('barbell-outline') }} />
      <Tabs.Screen name="comunidad" options={{ title: 'Comunidad', tabBarIcon: icon('people-outline') }} />
      <Tabs.Screen
        name="avisos"
        options={{ title: 'Avisos', tabBarIcon: icon('notifications-outline'), tabBarBadge: badge }}
      />
      <Tabs.Screen name="perfil" options={{ title: 'Perfil', tabBarIcon: icon('person-circle-outline') }} />
    </Tabs>
  );
}
