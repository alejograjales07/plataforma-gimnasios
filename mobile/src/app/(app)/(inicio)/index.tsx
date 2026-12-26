import { useQuery, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, RefreshControl, StyleSheet, Text, View } from 'react-native';

import { ApiError, messageOf } from '@/api/errors';
import { getUnreadCount } from '@/api/notifications';
import { queryKeys } from '@/api/queryKeys';
import { useAuth } from '@/auth/AuthProvider';
import { hasPermission, Permissions } from '@/auth/permissions';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { brand } from '@/config/brand';
import { MembershipCard } from '@/features/membership/MembershipCard';
import { NewsCard } from '@/features/news/NewsCard';
import { useNewsFeed } from '@/features/news/useNewsFeed';
import { useNewsLike } from '@/features/news/useNewsLike';
import { plural } from '@/lib/format';

export default function HomeScreen() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const [refreshing, setRefreshing] = useState(false);
  const like = useNewsLike();

  const unread = useQuery({ queryKey: queryKeys.unreadCount, queryFn: getUnreadCount });
  const news = useNewsFeed();

  async function refresh() {
    setRefreshing(true);
    await Promise.allSettled([
      queryClient.invalidateQueries({ queryKey: queryKeys.membership }),
      queryClient.invalidateQueries({ queryKey: queryKeys.unreadCount }),
      queryClient.invalidateQueries({ queryKey: queryKeys.news }),
    ]);
    setRefreshing(false);
  }

  const items = news.data?.pages.flatMap((page) => page.items) ?? [];
  const notLinked = news.error instanceof ApiError && news.error.code === 'MEMBER_NOT_LINKED';

  const header = (
    <View style={styles.header}>
      <Text style={styles.hello}>Hola, {user?.alias ?? 'miembro'}</Text>
      <MembershipCard />
      {unread.data !== undefined && unread.data > 0 && (
        <Pressable onPress={() => router.navigate('/avisos')} accessibilityRole="button">
          <Notice kind="info" text={`Tienes ${plural(unread.data, 'aviso sin leer', 'avisos sin leer')}. Toca para verlos.`} />
        </Pressable>
      )}
      {hasPermission(user, Permissions.NEWS_PUBLISH) && (
        <Button title="Publicar noticia" variant="secondary" onPress={() => router.push('/news/new')} />
      )}
      <Text style={styles.section}>Noticias del gimnasio</Text>
      {news.isPending && <ActivityIndicator />}
      {news.isError &&
        (notLinked ? (
          <Notice kind="info" text="Las noticias del gimnasio aparecerán cuando tu cuenta esté vinculada en recepción." />
        ) : (
          <View style={styles.gap}>
            <Notice kind="error" text={messageOf(news.error)} />
            <Button title="Reintentar" variant="secondary" onPress={() => void news.refetch()} />
          </View>
        ))}
      {news.isSuccess && items.length === 0 && <Text style={styles.muted}>Todavía no hay noticias.</Text>}
    </View>
  );

  return (
    <FlatList
      style={styles.list}
      contentContainerStyle={styles.content}
      contentInsetAdjustmentBehavior="automatic"
      data={items}
      keyExtractor={(item) => item.id}
      ListHeaderComponent={header}
      renderItem={({ item }) => (
        <NewsCard
          item={item}
          onOpen={() => router.push({ pathname: '/news/[id]', params: { id: item.id } })}
          onToggleLike={() => like.mutate({ newsId: item.id, liked: !item.likedByMe })}
          likeBusy={like.isPending && like.variables?.newsId === item.id}
        />
      )}
      ItemSeparatorComponent={Separator}
      onEndReached={() => {
        if (news.hasNextPage && !news.isFetchingNextPage) {
          void news.fetchNextPage();
        }
      }}
      onEndReachedThreshold={0.5}
      ListFooterComponent={news.isFetchingNextPage ? <ActivityIndicator style={styles.footer} /> : undefined}
      refreshControl={<RefreshControl refreshing={refreshing} onRefresh={() => void refresh()} />}
    />
  );
}

function Separator() {
  return <View style={styles.separator} />;
}

const styles = StyleSheet.create({
  list: { flex: 1, backgroundColor: brand.colors.background },
  content: { padding: 16, paddingBottom: 40 },
  header: { gap: 14, marginBottom: 14 },
  hello: { fontSize: 18, color: brand.colors.muted },
  section: { fontSize: 20, fontWeight: '700', color: brand.colors.text, marginTop: 6 },
  muted: { color: brand.colors.muted },
  gap: { gap: 10 },
  separator: { height: 12 },
  footer: { marginTop: 16 },
});
