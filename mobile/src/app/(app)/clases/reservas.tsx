import { useQuery } from '@tanstack/react-query';
import { ActivityIndicator, FlatList, RefreshControl, StyleSheet, Text, View } from 'react-native';

import { listMyReservations } from '@/api/classes';
import { messageOf } from '@/api/errors';
import { queryKeys } from '@/api/queryKeys';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { brand } from '@/config/brand';
import { useClassActions } from '@/features/classes/useClassActions';
import { formatDateTime, formatLongDay } from '@/lib/format';

/** Mis proximas clases grupales reservadas. */
export default function MyReservationsScreen() {
  const reservations = useQuery({ queryKey: queryKeys.myReservations, queryFn: listMyReservations });
  const { cancel, confirmCancel } = useClassActions();
  const now = reservations.dataUpdatedAt;

  return (
    <FlatList
      style={styles.list}
      contentContainerStyle={styles.content}
      data={reservations.data ?? []}
      keyExtractor={(reservation) => reservation.id}
      ListHeaderComponent={
        <View style={styles.header}>
          {reservations.isPending && <ActivityIndicator />}
          {reservations.isError && <Notice kind="error" text={messageOf(reservations.error)} />}
          {reservations.isSuccess && reservations.data.length === 0 && (
            <Text style={styles.muted}>No tienes clases reservadas. Elige una en el horario.</Text>
          )}
        </View>
      }
      ItemSeparatorComponent={Separator}
      renderItem={({ item }) => {
        // CANCELLED_BY_GYM: el gimnasio cancelo la clase y con ella la reserva.
        const sessionCancelled = item.status !== 'BOOKED' || item.sessionStatus === 'CANCELLED';
        const canCancel = !sessionCancelled && new Date(item.cancellableUntil).getTime() > now;
        return (
          <View style={styles.card}>
            <Text style={styles.when}>
              {formatLongDay(item.date)} · {item.startTime}
            </Text>
            <Text style={styles.name}>{item.classTypeName}</Text>
            <Text style={styles.muted}>{item.branchName}</Text>
            {sessionCancelled ? (
              <Text style={styles.cancelled}>
                El gimnasio canceló esta clase
                {item.sessionCancellationReason !== null ? `: ${item.sessionCancellationReason}` : '.'}
              </Text>
            ) : canCancel ? (
              <Button
                title="Cancelar mi reserva"
                variant="secondary"
                onPress={() => confirmCancel(item.id, item.classTypeName)}
                loading={cancel.isPending && cancel.variables === item.id}
              />
            ) : (
              <Text style={styles.muted}>Se podía cancelar hasta el {formatDateTime(item.cancellableUntil)}.</Text>
            )}
          </View>
        );
      }}
      refreshControl={
        <RefreshControl refreshing={reservations.isRefetching} onRefresh={() => void reservations.refetch()} />
      }
    />
  );
}

function Separator() {
  return <View style={styles.separator} />;
}

const styles = StyleSheet.create({
  list: { flex: 1, backgroundColor: brand.colors.background },
  content: { padding: 16, paddingBottom: 40 },
  header: { gap: 12, marginBottom: 12 },
  card: { backgroundColor: '#fff', borderRadius: 12, padding: 14, gap: 6, borderWidth: 1, borderColor: '#eceef1' },
  when: { color: brand.colors.primary, fontWeight: '600', textTransform: 'capitalize' },
  name: { fontSize: 17, fontWeight: '600', color: brand.colors.text },
  muted: { color: brand.colors.muted },
  cancelled: { color: brand.colors.error },
  separator: { height: 12 },
});
