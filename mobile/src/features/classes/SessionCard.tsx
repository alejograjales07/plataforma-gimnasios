import type { ReactNode } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import type { ClassSession } from '@/api/classes';
import { Button } from '@/components/Button';
import { brand } from '@/config/brand';
import { formatDateTime, plural } from '@/lib/format';

import { sessionAction } from './sessionAction';

type Props = {
  session: ClassSession;
  /** Id de mi reserva en esta clase (si tengo una). */
  reservationId: string | undefined;
  onReserve: () => void;
  onCancel: (reservationId: string) => void;
  busy: boolean;
  now: number;
};

export function SessionCard({ session, reservationId, onReserve, onCancel, busy, now }: Props) {
  const cancelled = session.status === 'CANCELLED';
  const next = sessionAction(session, reservationId, now);

  let action: ReactNode = null;
  switch (next.kind) {
    case 'reserve':
      action = <Button title="Reservar" onPress={onReserve} loading={busy} />;
      break;
    case 'cancel':
      action = (
        <Button
          title="Cancelar mi reserva"
          variant="secondary"
          onPress={() => onCancel(next.reservationId)}
          loading={busy}
        />
      );
      break;
    case 'opensLater':
      action = <Text style={styles.muted}>Reservas desde el {formatDateTime(next.opensAt)}</Text>;
      break;
    case 'full':
      action = <Text style={styles.muted}>Clase llena</Text>;
      break;
    default:
      // 'none' y 'reserved': sin boton.
      break;
  }

  return (
    <View style={[styles.card, cancelled && styles.cardCancelled]}>
      <View style={styles.row}>
        <Text style={styles.time}>{session.startTime}</Text>
        <Text style={styles.muted}>{session.durationMinutes} min</Text>
      </View>
      <Text style={styles.name}>{session.classTypeName}</Text>
      {session.instructorName !== null && <Text style={styles.muted}>Con {session.instructorName}</Text>}
      {cancelled ? (
        <Text style={styles.cancelled}>
          Cancelada{session.cancellationReason !== null ? `: ${session.cancellationReason}` : ''}
        </Text>
      ) : (
        <Text style={styles.muted}>
          {plural(session.availableSpots, 'cupo libre', 'cupos libres')} de {session.capacity}
        </Text>
      )}
      {session.reservedByMe && !cancelled && <Text style={styles.reserved}>✓ Reservada</Text>}
      {action}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { backgroundColor: '#fff', borderRadius: 12, padding: 14, gap: 6, borderWidth: 1, borderColor: '#eceef1' },
  cardCancelled: { opacity: 0.6 },
  row: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline' },
  time: { fontSize: 20, fontWeight: '700', color: brand.colors.text },
  name: { fontSize: 17, fontWeight: '600', color: brand.colors.text },
  muted: { color: brand.colors.muted },
  reserved: { color: brand.colors.success, fontWeight: '600' },
  cancelled: { color: brand.colors.error },
});
