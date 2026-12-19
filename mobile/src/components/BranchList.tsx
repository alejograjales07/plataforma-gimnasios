import { useQuery } from '@tanstack/react-query';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import { listBranches } from '@/api/branches';
import { messageOf } from '@/api/errors';
import { brand } from '@/config/brand';

import { Button } from './Button';

/** Sedes activas del gimnasio (publico). */
export function BranchList() {
  const branches = useQuery({ queryKey: ['branches'], queryFn: listBranches });

  if (branches.isPending) {
    return <ActivityIndicator />;
  }
  if (branches.isError) {
    return (
      <View style={styles.gap}>
        <Text style={styles.muted}>{messageOf(branches.error)}</Text>
        <Button title="Reintentar" variant="secondary" onPress={() => void branches.refetch()} />
      </View>
    );
  }
  if (branches.data.length === 0) {
    return <Text style={styles.muted}>Todavía no hay sedes activas.</Text>;
  }
  return (
    <View style={styles.gap}>
      {branches.data.map((branch) => (
        <View key={branch.id} style={styles.card}>
          <Text style={styles.name}>{branch.name}</Text>
          {branch.address !== null && <Text style={styles.muted}>{branch.address}</Text>}
          {branch.city !== null && <Text style={styles.muted}>{branch.city}</Text>}
        </View>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  gap: { gap: 10 },
  card: { padding: 14, borderRadius: 12, backgroundColor: brand.colors.surface, gap: 2 },
  name: { fontSize: 17, fontWeight: '600', color: brand.colors.text },
  muted: { color: brand.colors.muted },
});
