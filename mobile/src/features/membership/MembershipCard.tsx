import { useQuery } from '@tanstack/react-query';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';

import { messageOf } from '@/api/errors';
import { getMyMembership } from '@/api/membership';
import { queryKeys } from '@/api/queryKeys';
import { brand } from '@/config/brand';

import { describeMembership, type Tone } from './describe';

const TONES: Record<Tone, { background: string; accent: string }> = {
  ok: { background: brand.colors.successSurface, accent: brand.colors.success },
  warning: { background: '#fff4d6', accent: '#8a5a00' },
  neutral: { background: brand.colors.surface, accent: brand.colors.text },
};

export function MembershipCard() {
  const membership = useQuery({ queryKey: queryKeys.membership, queryFn: getMyMembership });

  if (membership.isPending) {
    return (
      <View style={[styles.card, { backgroundColor: brand.colors.surface }]}>
        <ActivityIndicator />
      </View>
    );
  }
  if (membership.isError) {
    return (
      <View style={[styles.card, { backgroundColor: brand.colors.surface }]}>
        <Text style={styles.line}>{messageOf(membership.error)}</Text>
      </View>
    );
  }
  const summary = describeMembership(membership.data);
  const tone = TONES[summary.tone];
  return (
    <View style={[styles.card, { backgroundColor: tone.background }]} accessibilityRole="summary">
      <Text style={styles.label}>Mi membresía</Text>
      <Text style={[styles.title, { color: tone.accent }]}>{summary.title}</Text>
      {summary.lines.map((line) => (
        <Text key={line} style={styles.line}>
          {line}
        </Text>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderRadius: 14, padding: 16, gap: 4 },
  label: { fontSize: 13, fontWeight: '600', color: brand.colors.muted, textTransform: 'uppercase' },
  title: { fontSize: 22, fontWeight: '700' },
  line: { fontSize: 15, lineHeight: 21, color: brand.colors.text },
});
