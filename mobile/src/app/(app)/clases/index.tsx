import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, FlatList, RefreshControl, ScrollView, StyleSheet, Text, View } from 'react-native';

import { listBranches } from '@/api/branches';
import { listClassWeek, listMyReservations } from '@/api/classes';
import { messageOf } from '@/api/errors';
import { queryKeys } from '@/api/queryKeys';
import { Button } from '@/components/Button';
import { Chip } from '@/components/Chip';
import { Notice } from '@/components/Notice';
import { brand } from '@/config/brand';
import { SessionCard } from '@/features/classes/SessionCard';
import { useClassActions } from '@/features/classes/useClassActions';
import { dayChip, formatLongDay, nextDays } from '@/lib/format';

/** Horario de clases grupales: 7 dias de la sede elegida (Tarea 12.5a). */
export default function ClassesScreen() {
  const branches = useQuery({ queryKey: queryKeys.branches, queryFn: listBranches });
  const [chosenBranch, setChosenBranch] = useState<string | null>(null);
  const branchId = chosenBranch ?? branches.data?.[0]?.id ?? null;

  const week = useQuery({
    queryKey: queryKeys.classWeek(branchId ?? ''),
    queryFn: () => listClassWeek(branchId ?? ''),
    enabled: branchId !== null,
    // Al cambiar de sede se conservan los dias en pantalla mientras carga la nueva.
    placeholderData: keepPreviousData,
  });
  const reservations = useQuery({ queryKey: queryKeys.myReservations, queryFn: listMyReservations });
  const { reserve, cancel, confirmCancel } = useClassActions();

  // "Ahora" = cuando llego el horario (sin leer el reloj durante el dibujo).
  const now = week.dataUpdatedAt;
  const days = week.isSuccess ? nextDays(7, new Date(now)) : [];
  const [chosenDay, setChosenDay] = useState<string | null>(null);
  const day = chosenDay !== null && days.includes(chosenDay) ? chosenDay : days[0];

  const loading = branches.isPending || week.isPending || week.isPlaceholderData;
  const sessions = loading
    ? []
    : (week.data ?? [])
        .filter((session) => session.date === day)
        .sort((a, b) => a.startsAt.localeCompare(b.startsAt));
  const booked = (reservations.data ?? []).filter((r) => r.status === 'BOOKED');
  const reservationBySession = new Map(booked.map((r) => [r.sessionId, r.id]));
  const upcoming = booked.length;

  const header = (
    <View style={styles.header}>
      <Button
        title={upcoming > 0 ? `Mis reservas (${upcoming})` : 'Mis reservas'}
        variant="secondary"
        onPress={() => router.push('/clases/reservas')}
      />

      {branches.data !== undefined && branches.data.length > 1 && (
        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.chips}>
          {branches.data.map((branch) => (
            <Chip
              key={branch.id}
              label={branch.name}
              selected={branch.id === branchId}
              onPress={() => setChosenBranch(branch.id)}
            />
          ))}
        </ScrollView>
      )}

      {days.length > 0 && (
        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.chips}>
          {days.map((value) => {
            const chip = dayChip(value);
            return (
              <Chip
                key={value}
                label={`${chip.weekday} ${chip.day}`}
                selected={value === day}
                onPress={() => setChosenDay(value)}
              />
            );
          })}
        </ScrollView>
      )}

      {day !== undefined && <Text style={styles.dayTitle}>{formatLongDay(day)}</Text>}
      {loading && !week.isError && <ActivityIndicator />}
      {branches.isError && <Notice kind="error" text={messageOf(branches.error)} />}
      {week.isError && <Notice kind="error" text={messageOf(week.error)} />}
      {week.isSuccess && !loading && sessions.length === 0 && (
        <Text style={styles.muted}>No hay clases este día en esta sede.</Text>
      )}
    </View>
  );

  return (
    <FlatList
      style={styles.list}
      contentContainerStyle={styles.content}
      contentInsetAdjustmentBehavior="automatic"
      data={sessions}
      keyExtractor={(session) => session.id}
      ListHeaderComponent={header}
      ItemSeparatorComponent={Separator}
      renderItem={({ item }) => (
        <SessionCard
          session={item}
          reservationId={reservationBySession.get(item.id)}
          onReserve={() => reserve.mutate(item.id)}
          onCancel={(reservationId) => confirmCancel(reservationId, item.classTypeName)}
          busy={
            (reserve.isPending && reserve.variables === item.id) ||
            (cancel.isPending && cancel.variables === reservationBySession.get(item.id))
          }
          now={now}
        />
      )}
      refreshControl={
        <RefreshControl
          refreshing={week.isRefetching}
          onRefresh={() => {
            void week.refetch();
            void reservations.refetch();
          }}
        />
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
  chips: { gap: 8 },
  dayTitle: { fontSize: 18, fontWeight: '700', color: brand.colors.text, textTransform: 'capitalize' },
  muted: { color: brand.colors.muted },
  separator: { height: 12 },
});
