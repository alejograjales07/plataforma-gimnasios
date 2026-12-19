import { useQuery } from '@tanstack/react-query';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, View } from 'react-native';

import { listBranches } from '@/api/branches';
import { messageOf } from '@/api/errors';
import { apiConfig } from '@/config/env';

/**
 * Primera pantalla (Tarea 12.2): comprueba que el celular llega al backend
 * mostrando las sedes activas. Se reemplaza por el inicio real en la 12.4.
 */
export default function BranchesScreen() {
  const branches = useQuery({ queryKey: ['branches'], queryFn: listBranches });

  return (
    <View style={styles.container}>
      {branches.isPending && <ActivityIndicator size="large" style={styles.center} />}

      {branches.isError && (
        <View style={styles.center}>
          <Text style={styles.error}>{messageOf(branches.error)}</Text>
          <Pressable
            style={styles.button}
            onPress={() => void branches.refetch()}
            disabled={branches.isFetching}
            accessibilityRole="button">
            <Text style={styles.buttonText}>{branches.isFetching ? 'Intentando…' : 'Reintentar'}</Text>
          </Pressable>
        </View>
      )}

      {branches.isSuccess && (
        <FlatList
          data={branches.data}
          keyExtractor={(branch) => branch.id}
          contentContainerStyle={styles.list}
          refreshing={branches.isRefetching}
          onRefresh={() => void branches.refetch()}
          ListEmptyComponent={<Text style={styles.muted}>Todavía no hay sedes activas.</Text>}
          renderItem={({ item }) => (
            <View style={styles.card}>
              <Text style={styles.name}>{item.name}</Text>
              {item.address !== null && <Text style={styles.muted}>{item.address}</Text>}
              {item.city !== null && <Text style={styles.muted}>{item.city}</Text>}
            </View>
          )}
        />
      )}

      {__DEV__ && (
        <Text style={styles.footer}>
          Servidor: {apiConfig.ok ? apiConfig.baseUrl : 'sin configurar'}
        </Text>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: 24, gap: 16 },
  list: { padding: 16, gap: 12 },
  card: { padding: 16, borderRadius: 12, backgroundColor: 'rgba(127,127,127,0.12)', gap: 4 },
  name: { fontSize: 18, fontWeight: '600' },
  muted: { opacity: 0.7 },
  error: { textAlign: 'center', fontSize: 16 },
  button: { paddingVertical: 12, paddingHorizontal: 24, borderRadius: 10, backgroundColor: '#1d7a46' },
  buttonText: { color: '#fff', fontWeight: '600' },
  footer: { textAlign: 'center', fontSize: 12, opacity: 0.5, padding: 12 },
});
