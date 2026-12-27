import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Alert } from 'react-native';

import { cancelReservation, reserveSession } from '@/api/classes';
import { messageOf } from '@/api/errors';
import { queryKeys } from '@/api/queryKeys';

/**
 * Reservar y cancelar clases grupales. Al terminar (bien o mal) se refrescan
 * el horario y mis reservas, para mostrar los cupos reales.
 */
export function useClassActions() {
  const queryClient = useQueryClient();
  const refresh = () => queryClient.invalidateQueries({ queryKey: queryKeys.classes });

  const reserve = useMutation({
    mutationFn: (sessionId: string) => reserveSession(sessionId),
    onSettled: refresh,
    onError: (cause) => Alert.alert('No se pudo reservar', messageOf(cause)),
  });

  const cancel = useMutation({
    mutationFn: (reservationId: string) => cancelReservation(reservationId),
    onSettled: refresh,
    onError: (cause) => Alert.alert('No se pudo cancelar', messageOf(cause)),
  });

  function confirmCancel(reservationId: string, className: string) {
    Alert.alert('Cancelar reserva', `¿Seguro que quieres cancelar tu cupo en ${className}?`, [
      { text: 'No', style: 'cancel' },
      { text: 'Sí, cancelar', style: 'destructive', onPress: () => cancel.mutate(reservationId) },
    ]);
  }

  return { reserve, cancel, confirmCancel };
}
