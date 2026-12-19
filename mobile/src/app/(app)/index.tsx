import { StyleSheet, Text, View } from 'react-native';

import { useAuth } from '@/auth/AuthProvider';
import { BranchList } from '@/components/BranchList';
import { Button } from '@/components/Button';
import { Screen } from '@/components/Screen';
import { apiConfig } from '@/config/env';
import { brand } from '@/config/brand';

/** Inicio temporal (Tarea 12.3): confirma la sesion. El inicio real llega en la 12.4. */
export default function HomeScreen() {
  const { user, signOut } = useAuth();

  return (
    <Screen>
      <View style={styles.card}>
        <Text style={styles.hello}>Hola, {user?.alias ?? 'miembro'}</Text>
        <Text style={styles.muted}>{user?.email}</Text>
        {user !== null && user.roles.length > 0 && (
          <Text style={styles.muted}>Roles: {user.roles.join(', ')}</Text>
        )}
      </View>

      <Text style={styles.section}>Sedes</Text>
      <BranchList />

      <Button title="Cerrar sesión" variant="secondary" onPress={() => void signOut()} />

      {__DEV__ && (
        <Text style={styles.footer}>Servidor: {apiConfig.ok ? apiConfig.baseUrl : 'sin configurar'}</Text>
      )}
    </Screen>
  );
}

const styles = StyleSheet.create({
  card: { padding: 16, borderRadius: 12, backgroundColor: brand.colors.surface, gap: 4 },
  hello: { fontSize: 22, fontWeight: '700', color: brand.colors.text },
  muted: { color: brand.colors.muted },
  section: { fontSize: 18, fontWeight: '700', color: brand.colors.text, marginTop: 8 },
  footer: { textAlign: 'center', fontSize: 12, color: brand.colors.muted, marginTop: 8 },
});
