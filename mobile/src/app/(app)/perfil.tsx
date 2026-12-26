import { StyleSheet, Text, View } from 'react-native';

import { useAuth } from '@/auth/AuthProvider';
import { Button } from '@/components/Button';
import { Screen } from '@/components/Screen';
import { brand } from '@/config/brand';
import { apiConfig } from '@/config/env';

const ROLE_NAMES: Record<string, string> = {
  MEMBER: 'Miembro',
  INSTRUCTOR: 'Instructor',
  RECEPTIONIST: 'Recepción',
  BRANCH_ADMIN: 'Administración de sede',
  GYM_ADMIN: 'Administración del gimnasio',
};

export default function ProfileScreen() {
  const { user, signOut } = useAuth();

  return (
    <Screen>
      <View style={styles.card}>
        <Text style={styles.alias}>{user?.alias ?? 'Sin alias'}</Text>
        <Text style={styles.muted}>{user?.email}</Text>
        {user !== null && user.roles.length > 0 && (
          <Text style={styles.muted}>{user.roles.map((role) => ROLE_NAMES[role] ?? role).join(' · ')}</Text>
        )}
      </View>
      <Button title="Cerrar sesión" variant="secondary" onPress={() => void signOut()} />
      {__DEV__ && (
        <Text style={styles.footer}>Servidor: {apiConfig.ok ? apiConfig.baseUrl : 'sin configurar'}</Text>
      )}
    </Screen>
  );
}

const styles = StyleSheet.create({
  card: { padding: 16, borderRadius: 12, backgroundColor: brand.colors.surface, gap: 4 },
  alias: { fontSize: 22, fontWeight: '700', color: brand.colors.text },
  muted: { color: brand.colors.muted },
  footer: { textAlign: 'center', fontSize: 12, color: brand.colors.muted, marginTop: 8 },
});
