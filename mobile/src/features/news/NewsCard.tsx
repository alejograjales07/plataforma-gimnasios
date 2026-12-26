import { Ionicons } from '@expo/vector-icons';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import type { NewsItem } from '@/api/news';
import { brand } from '@/config/brand';
import { formatDateTime } from '@/lib/format';

type Props = {
  item: NewsItem;
  onOpen?: () => void;
  onToggleLike: () => void;
  likeBusy?: boolean;
  /** En el detalle se muestra el texto completo. */
  full?: boolean;
};

export function NewsCard({ item, onOpen, onToggleLike, likeBusy = false, full = false }: Props) {
  return (
    <View style={styles.card}>
      <Pressable onPress={onOpen} disabled={onOpen === undefined} accessibilityRole={onOpen ? 'button' : undefined}>
        <Text style={styles.meta}>
          {item.publisher}
          {item.branchName !== null ? ` · ${item.branchName}` : ''} · {formatDateTime(item.createdAt)}
        </Text>
        <Text style={styles.title}>{item.title}</Text>
        <Text style={styles.body} numberOfLines={full ? undefined : 4}>
          {item.body}
        </Text>
      </Pressable>
      <View style={styles.actions}>
        <Pressable
          onPress={onToggleLike}
          disabled={likeBusy}
          hitSlop={8}
          accessibilityRole="button"
          accessibilityLabel={item.likedByMe ? 'Quitar me gusta' : 'Me gusta'}
          style={styles.action}>
          <Ionicons
            name={item.likedByMe ? 'heart' : 'heart-outline'}
            size={20}
            color={item.likedByMe ? brand.colors.error : brand.colors.muted}
          />
          <Text style={styles.count}>{item.likes}</Text>
        </Pressable>
        <Pressable
          onPress={onOpen}
          disabled={onOpen === undefined}
          hitSlop={8}
          accessibilityRole="button"
          accessibilityLabel="Ver comentarios"
          style={styles.action}>
          <Ionicons name="chatbubble-outline" size={19} color={brand.colors.muted} />
          <Text style={styles.count}>{item.comments}</Text>
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  card: { backgroundColor: '#fff', borderRadius: 12, padding: 14, gap: 10, borderWidth: 1, borderColor: '#eceef1' },
  meta: { color: brand.colors.muted, fontSize: 13, marginBottom: 4 },
  title: { fontSize: 18, fontWeight: '700', color: brand.colors.text, marginBottom: 4 },
  body: { fontSize: 15, lineHeight: 21, color: brand.colors.text },
  actions: { flexDirection: 'row', gap: 24 },
  action: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  count: { color: brand.colors.muted, fontSize: 14 },
});
